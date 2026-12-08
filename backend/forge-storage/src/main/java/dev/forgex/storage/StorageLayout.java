package dev.forgex.storage;

import dev.forgex.core.platform.StorageArea;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Creates and exposes the platform storage layout.
 *
 * <p>Layout: {@code packages/{providers,templates}}, {@code generations/{workspaces,artifacts}},
 * {@code backups}, {@code logs}. Storage keys are platform-generated and must be resolved through
 * {@link StoragePaths#resolveWithin(Path, String)}.
 */
public final class StorageLayout {

    private final Path root;
    private final Map<StorageArea, Path> areas = new EnumMap<>(StorageArea.class);

    public StorageLayout(Path root) {
        this.root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
        areas.put(StorageArea.PACKAGES, this.root.resolve("packages"));
        areas.put(StorageArea.WORKSPACES, this.root.resolve("generations").resolve("workspaces"));
        areas.put(StorageArea.ARTIFACTS, this.root.resolve("generations").resolve("artifacts"));
        areas.put(StorageArea.BACKUPS, this.root.resolve("backups"));
        areas.put(StorageArea.LOGS, this.root.resolve("logs"));
    }

    public Path root() {
        return root;
    }

    public Path area(StorageArea storageArea) {
        return areas.get(Objects.requireNonNull(storageArea, "storageArea"));
    }

    public Path providersDirectory() {
        return root.resolve("packages").resolve("providers");
    }

    public Path templatesDirectory() {
        return root.resolve("packages").resolve("templates");
    }

    public Path workspacesDirectory() {
        return area(StorageArea.WORKSPACES);
    }

    public Path artifactsDirectory() {
        return area(StorageArea.ARTIFACTS);
    }

    public void initialize() {
        if (Files.exists(root, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(root)) {
            throw new StorageInitializationException("Storage root exists but is not a directory");
        }
        try {
            Files.createDirectories(root);
            for (Path directory : areas.values()) {
                Files.createDirectories(directory);
            }
            Files.createDirectories(providersDirectory());
            Files.createDirectories(templatesDirectory());
            Files.createDirectories(root.resolve("generations"));
            probeWritable();
        } catch (IOException e) {
            throw new StorageInitializationException("Could not initialize storage directories", e);
        }
    }

    private void probeWritable() throws IOException {
        Path probe = Files.createTempFile(root, ".forgex-write-probe-", ".tmp");
        Files.delete(probe);
    }
}
