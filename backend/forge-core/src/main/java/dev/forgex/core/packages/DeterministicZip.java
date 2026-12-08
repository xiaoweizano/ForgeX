package dev.forgex.core.packages;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Builds ZIP archives deterministically (ADR-022): entries sorted by path, fixed 1980-01-01T00:00:00Z
 * timestamps and normalized attributes. Used for built-in packages and test fixtures.
 */
public final class DeterministicZip {

    /** 1980-01-01T00:00:00Z in epoch millis; the minimum representable ZIP timestamp. */
    public static final long FIXED_TIMESTAMP = 315_532_800_000L;

    private DeterministicZip() {}

    public static byte[] build(Map<String, byte[]> files) {
        SortedMap<String, byte[]> sorted = new TreeMap<>();
        files.forEach((path, content) -> sorted.put(normalize(path), content));
        var output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, byte[]> entry : sorted.entrySet()) {
                ZipEntry zipEntry = new ZipEntry(entry.getKey());
                zipEntry.setTime(FIXED_TIMESTAMP);
                byte[] content = entry.getValue();
                if (content.length == 0) {
                    zipEntry.setMethod(ZipEntry.STORED);
                    zipEntry.setSize(0);
                    zipEntry.setCompressedSize(0);
                    zipEntry.setCrc(0);
                } else {
                    zipEntry.setMethod(ZipEntry.DEFLATED);
                    zipEntry.setSize(content.length);
                }
                zip.putNextEntry(zipEntry);
                if (content.length > 0) {
                    zip.write(content);
                }
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not build archive", e);
        }
        return output.toByteArray();
    }

    private static String normalize(String path) {
        String normalized = path.replace('\\', '/');
        if (normalized.startsWith("/")
                || normalized.contains("//")
                || normalized.endsWith("/")
                || normalized.equals(".")
                || normalized.startsWith("./")
                || normalized.contains("/./")
                || normalized.equals("..")
                || normalized.startsWith("../")
                || normalized.contains("/../")) {
            throw new IllegalArgumentException("Archive entry paths must be relative file paths: " + path);
        }
        return normalized;
    }
}
