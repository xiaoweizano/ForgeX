package dev.forgex.core.platform;

import java.util.Objects;

/** Usage of one storage area. */
public record StorageAreaUsage(String area, long fileCount, long sizeBytes) {

    public StorageAreaUsage {
        Objects.requireNonNull(area, "area");
        if (fileCount < 0) {
            throw new IllegalArgumentException("fileCount must not be negative");
        }
        if (sizeBytes < 0) {
            throw new IllegalArgumentException("sizeBytes must not be negative");
        }
    }
}
