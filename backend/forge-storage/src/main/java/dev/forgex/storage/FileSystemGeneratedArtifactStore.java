package dev.forgex.storage;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.generation.ports.GeneratedArtifactStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Filesystem store for generated ZIP artifacts and reports under the {@code artifacts} area.
 * Keys are platform-generated ({@code artifacts/<ulid>.<ext>}); reads validate containment.
 */
public class FileSystemGeneratedArtifactStore implements GeneratedArtifactStore {

    private static final Set<String> EXTENSIONS = Set.of("zip", "json");

    private final StorageLayout layout;
    private final IdGenerator idGenerator;

    public FileSystemGeneratedArtifactStore(StorageLayout layout, IdGenerator idGenerator) {
        this.layout = layout;
        this.idGenerator = idGenerator;
    }

    @Override
    public String store(byte[] content, String fileNameExtension) {
        Objects.requireNonNull(content, "content");
        String extension = fileNameExtension == null
                ? ""
                : fileNameExtension.toLowerCase(Locale.ROOT).strip();
        if (!EXTENSIONS.contains(extension)) {
            throw new ForgeXException(ApiErrorCode.BAD_REQUEST, "Unsupported artifact extension.");
        }
        String key = "artifacts/" + idGenerator.generate() + "." + extension;
        Path target = resolve(key);
        try {
            Path temp = Files.createTempFile(target.getParent(), ".artifact-", ".tmp");
            try {
                Files.write(temp, content);
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException e) {
            throw new ForgeXException(ApiErrorCode.STORAGE_UNAVAILABLE, "Could not store the artifact.", e);
        }
        return key;
    }

    @Override
    public byte[] read(String storageKey) {
        Path file = resolve(storageKey);
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new ForgeXException(ApiErrorCode.STORAGE_UNAVAILABLE, "Could not read the artifact.", e);
        }
    }

    @Override
    public void delete(String storageKey) {
        Path file = resolve(storageKey);
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new ForgeXException(ApiErrorCode.STORAGE_UNAVAILABLE, "Could not delete the artifact.", e);
        }
    }

    private Path resolve(String storageKey) {
        if (!storageKey.startsWith("artifacts/")) {
            throw new ForgeXException(ApiErrorCode.BAD_REQUEST, "Storage key is not an artifact key.");
        }
        return StoragePaths.resolveWithin(layout.artifactsDirectory(), storageKey.substring("artifacts/".length()));
    }
}
