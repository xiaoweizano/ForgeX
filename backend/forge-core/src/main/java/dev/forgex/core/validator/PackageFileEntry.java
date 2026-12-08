package dev.forgex.core.validator;

import java.util.Objects;

/** One file inside a package archive with its computed integrity data. */
public record PackageFileEntry(String path, String sha256, long sizeBytes) {

    public PackageFileEntry {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(sha256, "sha256");
        if (sizeBytes < 0) {
            throw new IllegalArgumentException("sizeBytes must not be negative");
        }
    }
}
