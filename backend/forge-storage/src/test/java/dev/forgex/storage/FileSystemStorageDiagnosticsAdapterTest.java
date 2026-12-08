package dev.forgex.storage;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.platform.StorageAreaUsage;
import dev.forgex.core.platform.StorageDiagnostics;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileSystemStorageDiagnosticsAdapterTest {

    @TempDir
    Path tempDir;

    @Test
    void reportsAvailabilityWritabilityAndAreaUsage() throws Exception {
        StorageLayout layout = new StorageLayout(tempDir.resolve("storage"));
        layout.initialize();
        Files.writeString(layout.artifactsDirectory().resolve("demo.zip"), "zip-bytes");
        Files.createDirectories(layout.providersDirectory().resolve("nested"));
        Files.writeString(layout.providersDirectory().resolve("nested/package.zip"), "pk");

        StorageDiagnostics diagnostics = new FileSystemStorageDiagnosticsAdapter(layout).diagnose();

        assertThat(diagnostics.available()).isTrue();
        assertThat(diagnostics.writable()).isTrue();
        assertThat(diagnostics.totalBytes()).isPositive();
        Map<String, StorageAreaUsage> areas =
                diagnostics.areas().stream().collect(Collectors.toMap(StorageAreaUsage::area, Function.identity()));
        assertThat(areas.get("artifacts").fileCount()).isEqualTo(1);
        assertThat(areas.get("artifacts").sizeBytes()).isEqualTo("zip-bytes".length());
        assertThat(areas.get("packages").fileCount()).isEqualTo(1);
        assertThat(areas.get("backups").fileCount()).isZero();
        assertThat(diagnostics.messages()).isEmpty();
    }

    @Test
    void reportsMissingRootWithoutLeakingPaths() throws Exception {
        StorageLayout layout = new StorageLayout(tempDir.resolve("missing"));

        StorageDiagnostics diagnostics = new FileSystemStorageDiagnosticsAdapter(layout).diagnose();

        assertThat(diagnostics.available()).isFalse();
        assertThat(diagnostics.writable()).isFalse();
        assertThat(diagnostics.messages()).contains("Storage root is not available");
        assertThat(diagnostics.messages())
                .noneMatch(message -> message.contains(tempDir.toAbsolutePath().toString()));
    }

    @Test
    void boundsTheScanAndReportsTruncation() throws Exception {
        StorageLayout layout = new StorageLayout(tempDir.resolve("bounded"));
        layout.initialize();
        Files.writeString(layout.artifactsDirectory().resolve("one.zip"), "1");
        Files.writeString(layout.artifactsDirectory().resolve("two.zip"), "2");

        StorageDiagnostics diagnostics = new FileSystemStorageDiagnosticsAdapter(layout, 1).diagnose();

        StorageAreaUsage artifacts = diagnostics.areas().stream()
                .filter(area -> area.area().equals("artifacts"))
                .findFirst()
                .orElseThrow();
        assertThat(artifacts.fileCount()).isEqualTo(1);
        assertThat(diagnostics.messages()).anyMatch(message -> message.contains("truncated after 1 files"));
    }
}
