package dev.forgex.core.packages.ports;

import dev.forgex.core.packages.PackageType;

/**
 * Storage port for package archive blobs.
 *
 * <p>Keys are platform-generated; callers never supply user-controlled paths. Blobs are immutable
 * once written.
 */
public interface PackageBlobStore {

    String store(PackageType type, byte[] content);

    byte[] read(PackageType type, String storageKey);
}
