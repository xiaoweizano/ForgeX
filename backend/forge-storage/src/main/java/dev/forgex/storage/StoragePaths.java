package dev.forgex.storage;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.regex.Pattern;

/** Path-containment helpers for platform-generated storage keys. */
public final class StoragePaths {

    private static final Pattern STORAGE_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9._/-]+$");

    private StoragePaths() {}

    /**
     * Resolves a platform storage key below {@code base}.
     *
     * <p>Rejects absolute paths, drive letters, backslashes, empty segments, trailing separators,
     * {@code .}/{@code ..} segments and any result that escapes {@code base}. This check is
     * defense-in-depth; callers must also ensure the base itself is trusted.
     */
    public static Path resolveWithin(Path base, String storageKey) {
        Objects.requireNonNull(base, "base");
        if (storageKey == null || storageKey.isBlank()) {
            throw new UnsafeStoragePathException("Storage key must not be blank");
        }
        if (storageKey.contains("\\")) {
            throw new UnsafeStoragePathException("Storage key must use forward slashes");
        }
        if (storageKey.startsWith("/") || storageKey.endsWith("/")) {
            throw new UnsafeStoragePathException("Storage key must be relative and must not end with '/'");
        }
        if (storageKey.contains("//")) {
            throw new UnsafeStoragePathException("Storage key must not contain empty segments");
        }
        if (!STORAGE_KEY_PATTERN.matcher(storageKey).matches()) {
            throw new UnsafeStoragePathException("Storage key contains unsupported characters");
        }

        final Path relative;
        try {
            relative = Path.of(storageKey);
        } catch (InvalidPathException e) {
            throw new UnsafeStoragePathException("Storage key is not a valid path");
        }
        if (relative.isAbsolute()) {
            throw new UnsafeStoragePathException("Storage key must be relative");
        }
        for (Path segment : relative) {
            String name = segment.toString();
            if (name.equals(".") || name.equals("..")) {
                throw new UnsafeStoragePathException("Storage key must not contain dot segments");
            }
        }

        Path normalizedBase = base.toAbsolutePath().normalize();
        Path resolved = normalizedBase.resolve(relative).normalize();
        if (resolved.equals(normalizedBase) || !resolved.startsWith(normalizedBase)) {
            throw new UnsafeStoragePathException("Storage key escapes its base directory");
        }
        return resolved;
    }
}
