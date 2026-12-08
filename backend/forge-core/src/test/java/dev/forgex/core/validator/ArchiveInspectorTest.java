package dev.forgex.core.validator;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.PackageType;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class ArchiveInspectorTest {

    private static final ArchiveLimits LIMITS = new ArchiveLimits(1_000_000, 100, 100_000, 500_000, 200);

    private final ArchiveInspector inspector = new ArchiveInspector();

    @Test
    void inspectsFilesAndLocatesManifest() {
        Map<String, byte[]> files = new HashMap<>();
        files.put("provider.yaml", "schemaVersion: \"1\"\n".getBytes());
        files.put("templates/config/a.yml", "key: value\n".getBytes());
        byte[] archive = DeterministicZip.build(files);

        ArchiveInspection inspection = inspector.inspect(PackageType.PROVIDER, archive, LIMITS);

        assertThat(inspection.report().hasErrors()).isFalse();
        assertThat(inspection.entryCount()).isEqualTo(2);
        assertThat(inspection.filePaths()).containsExactlyInAnyOrder("provider.yaml", "templates/config/a.yml");
        assertThat(inspection.manifestBytes()).isNotNull();
        assertThat(inspection.files()).allSatisfy(entry -> entry.sha256().matches("^[a-f0-9]{64}$"));
    }

    @Test
    void rejectsTraversalAbsoluteAndDuplicatePaths() throws IOException {
        byte[] archive = rawZip(Map.of(
                "provider.yaml", "a: 1\n".getBytes(),
                "../evil.txt", "x".getBytes(),
                "/abs.txt", "x".getBytes(),
                "back\\slash.txt", "x".getBytes(),
                "a/../b.txt", "x".getBytes(),
                "bad segment.txt", "x".getBytes()));

        ArchiveInspection inspection = inspector.inspect(PackageType.PROVIDER, archive, LIMITS);

        assertThat(inspection.report().hasErrors()).isTrue();
        assertThat(inspection.report().diagnostics())
                .extracting(ValidationDiagnostic::code)
                .containsOnly("UNSAFE_ENTRY_PATH");
    }

    @Test
    void rejectsDuplicateEntryPaths() {
        byte[] first = DeterministicZip.build(Map.of("provider.yaml", "a: 1\n".getBytes()));
        byte[] second = DeterministicZip.build(Map.of("provider.yaml", "a: 2\n".getBytes()));
        byte[] archive = concat(stripCentralDirectory(first), second);

        ArchiveInspection inspection = inspector.inspect(PackageType.PROVIDER, archive, LIMITS);

        assertThat(inspection.report().diagnostics())
                .extracting(ValidationDiagnostic::code)
                .contains("DUPLICATE_ENTRY_PATH");
    }

    @Test
    void rejectsCorruptArchives() {
        byte[] archive = concat(new byte[] {'P', 'K', 0x03, 0x04}, "garbage-not-a-real-zip-structure".getBytes());

        ArchiveInspection inspection = inspector.inspect(PackageType.PROVIDER, archive, LIMITS);

        assertThat(inspection.report().diagnostics())
                .extracting(ValidationDiagnostic::code)
                .contains("ARCHIVE_CORRUPT");
    }

    @Test
    void rejectsMissingManifestAndFlagsAlternate() {
        Map<String, byte[]> files = new HashMap<>();
        files.put("provider.yml", "a: 1\n".getBytes());
        files.put("README.md", "readme".getBytes());
        byte[] archive = DeterministicZip.build(files);

        ArchiveInspection inspection = inspector.inspect(PackageType.PROVIDER, archive, LIMITS);

        assertThat(inspection.report().diagnostics())
                .extracting(ValidationDiagnostic::code)
                .contains("MANIFEST_MISSING", "DUPLICATE_MANIFEST_CANDIDATE");
    }

    @Test
    void enforcesEntryFileAndTotalLimits() {
        ArchiveLimits tight = new ArchiveLimits(1_000_000, 2, 10, 15, 200);
        Map<String, byte[]> files = new HashMap<>();
        files.put("provider.yaml", "a: 1\n".getBytes());
        files.put("big1.txt", "1234567890123".getBytes());
        files.put("big2.txt", "1234567890123".getBytes());
        byte[] archive = DeterministicZip.build(files);

        ArchiveInspection inspection = inspector.inspect(PackageType.PROVIDER, archive, tight);

        assertThat(inspection.report().diagnostics())
                .extracting(ValidationDiagnostic::code)
                .contains("FILE_TOO_LARGE");
    }

    @Test
    void rejectsArchiveBombs() {
        ArchiveLimits strict = new ArchiveLimits(1_000_000, 100, 100_000, 10_000_000, 10);
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 100_000; i++) {
            big.append('0');
        }
        Map<String, byte[]> files = Map.of(
                "provider.yaml",
                "a: 1\n".getBytes(),
                "zeros.txt",
                big.toString().getBytes());
        byte[] archive = DeterministicZip.build(files);
        assertThat(archive.length).isLessThan(2_000);

        ArchiveInspection inspection = inspector.inspect(PackageType.PROVIDER, archive, strict);

        assertThat(inspection.report().diagnostics())
                .extracting(ValidationDiagnostic::code)
                .contains("ARCHIVE_BOMB");
    }

    /**
     * Removes the central directory from a single-entry archive so a second archive (with the
     * same entry name) can be appended, producing a duplicate-entry fixture.
     */
    private static byte[] stripCentralDirectory(byte[] archive) {
        for (int i = 0; i < archive.length - 3; i++) {
            if (archive[i] == 'P' && archive[i + 1] == 'K' && archive[i + 2] == 0x01 && archive[i + 3] == 0x02) {
                byte[] truncated = new byte[i];
                System.arraycopy(archive, 0, truncated, 0, i);
                return truncated;
            }
        }
        throw new IllegalStateException("No central directory signature found");
    }
    /** Builds an archive without trusted-builder path normalization, for hostile fixtures. */
    private static byte[] rawZip(Map<String, byte[]> files) throws IOException {
        var output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, byte[]> entry : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        return output.toByteArray();
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] combined = new byte[first.length + second.length];
        System.arraycopy(first, 0, combined, 0, first.length);
        System.arraycopy(second, 0, combined, first.length, second.length);
        return combined;
    }
}
