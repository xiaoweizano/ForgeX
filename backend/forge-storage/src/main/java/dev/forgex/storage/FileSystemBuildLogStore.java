package dev.forgex.storage;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.build.ports.BuildLogStore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Stores sanitized build logs under the {@code logs} storage area with platform-generated keys.
 * Logs are stored as {@code logs/build-<ulid>.log}.
 */
public class FileSystemBuildLogStore implements BuildLogStore {

    private final StorageLayout layout;
    private final IdGenerator idGenerator;

    public FileSystemBuildLogStore(StorageLayout layout, IdGenerator idGenerator) {
        this.layout = layout;
        this.idGenerator = idGenerator;
    }

    @Override
    public String store(String jobId, String log) {
        String key = "logs/build-" + idGenerator.generate() + ".log";
        Path target = resolve(key);
        try {
            Path temp = Files.createTempFile(target.getParent(), ".build-log-", ".tmp");
            try {
                Files.writeString(temp, log == null ? "" : log, StandardCharsets.UTF_8);
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException e) {
            throw new ForgeXException(ApiErrorCode.STORAGE_UNAVAILABLE, "Could not store the build log.", e);
        }
        return key;
    }

    @Override
    public String read(String storageKey) {
        Path file = resolve(storageKey);
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ForgeXException(ApiErrorCode.STORAGE_UNAVAILABLE, "Could not read the build log.", e);
        }
    }

    private Path resolve(String storageKey) {
        if (!storageKey.startsWith("logs/")) {
            throw new ForgeXException(ApiErrorCode.BAD_REQUEST, "Storage key is not a build log key.");
        }
        return StoragePaths.resolveWithin(
                layout.area(dev.forgex.core.platform.StorageArea.LOGS), storageKey.substring("logs/".length()));
    }
}
