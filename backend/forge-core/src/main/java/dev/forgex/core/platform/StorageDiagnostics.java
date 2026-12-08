package dev.forgex.core.platform;

import java.util.List;
import java.util.Objects;

/**
 * Storage diagnostics safe for API exposure.
 *
 * <p>Absolute filesystem paths are deliberately absent.
 */
public record StorageDiagnostics(
        boolean available,
        boolean writable,
        long totalBytes,
        long usableBytes,
        List<StorageAreaUsage> areas,
        List<String> messages) {

    public StorageDiagnostics {
        areas = List.copyOf(Objects.requireNonNull(areas, "areas"));
        messages = List.copyOf(Objects.requireNonNull(messages, "messages"));
        if (totalBytes < 0 || usableBytes < 0) {
            throw new IllegalArgumentException("storage sizes must not be negative");
        }
    }
}
