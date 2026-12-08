package dev.forgex.storage;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.ports.PackageBlobStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;

/**
 * Filesystem package blob store.
 *
 * <p>Blobs live under the {@code packages} storage area with platform-generated keys of the form
 * {@code providers/<ulid>.zip} / {@code templates/<ulid>.zip}. Writes go through a temp file and an
 * atomic move; reads resolve the key inside the trusted root and reject traversal.
 */
public class FileSystemPackageBlobStore implements PackageBlobStore {

    private final StorageLayout layout;
    private final IdGenerator idGenerator;

    public FileSystemPackageBlobStore(StorageLayout layout, IdGenerator idGenerator) {
        this.layout = layout;
        this.idGenerator = idGenerator;
    }

    @Override
    public String store(PackageType type, byte[] content) {
        Objects.requireNonNull(content, "content");
        String prefix = type.apiName() + "s";
        String key = prefix + "/" + idGenerator.generate() + ".zip";
        Path target = resolve(type, key);
        try {
            Path temp = Files.createTempFile(target.getParent(), ".upload-", ".tmp");
            try {
                Files.write(temp, content);
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException e) {
            throw new ForgeXException(ApiErrorCode.STORAGE_UNAVAILABLE, "Could not store the package archive.", e);
        }
        return key;
    }

    @Override
    public byte[] read(PackageType type, String storageKey) {
        Path file = resolve(type, storageKey);
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new ForgeXException(ApiErrorCode.STORAGE_UNAVAILABLE, "Could not read the package archive.", e);
        }
    }

    private Path resolve(PackageType type, String storageKey) {
        String prefix = type.apiName() + "s/";
        if (!storageKey.startsWith(prefix)) {
            throw new ForgeXException(ApiErrorCode.BAD_REQUEST, "Storage key does not match the package type.");
        }
        Path base = type == PackageType.PROVIDER ? layout.providersDirectory() : layout.templatesDirectory();
        return StoragePaths.resolveWithin(base, storageKey.substring(prefix.length()));
    }
}
