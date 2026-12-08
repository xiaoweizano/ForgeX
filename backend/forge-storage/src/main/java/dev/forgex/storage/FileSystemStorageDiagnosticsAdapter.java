package dev.forgex.storage;

import dev.forgex.core.platform.StorageArea;
import dev.forgex.core.platform.StorageAreaUsage;
import dev.forgex.core.platform.StorageDiagnostics;
import dev.forgex.core.platform.StorageDiagnosticsPort;
import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Filesystem storage diagnostics with bounded scanning.
 *
 * <p>Symlinks are not followed, paths are not returned to callers and a large directory can only
 * consume a bounded amount of work.
 */
public final class FileSystemStorageDiagnosticsAdapter implements StorageDiagnosticsPort {

    static final int DEFAULT_MAX_SCANNED_FILES = 200_000;
    private static final int MAX_WALK_DEPTH = 32;

    private final StorageLayout layout;
    private final int maxScannedFiles;

    public FileSystemStorageDiagnosticsAdapter(StorageLayout layout) {
        this(layout, DEFAULT_MAX_SCANNED_FILES);
    }

    FileSystemStorageDiagnosticsAdapter(StorageLayout layout, int maxScannedFiles) {
        this.layout = Objects.requireNonNull(layout, "layout");
        if (maxScannedFiles < 1) {
            throw new IllegalArgumentException("maxScannedFiles must be positive");
        }
        this.maxScannedFiles = maxScannedFiles;
    }

    @Override
    public StorageDiagnostics diagnose() {
        Path root = layout.root();
        List<String> messages = new ArrayList<>();
        boolean available = Files.isDirectory(root);
        boolean writable = available && probeWritable(root, messages);
        long totalBytes = 0;
        long usableBytes = 0;

        if (available) {
            try {
                FileStore fileStore = Files.getFileStore(root);
                totalBytes = fileStore.getTotalSpace();
                usableBytes = fileStore.getUsableSpace();
            } catch (IOException e) {
                messages.add("Could not read filesystem capacity");
            }
        } else {
            messages.add("Storage root is not available");
        }

        List<StorageAreaUsage> areas = new ArrayList<>();
        for (StorageArea area : StorageArea.values()) {
            areas.add(scanArea(area, messages));
        }
        return new StorageDiagnostics(available, writable, totalBytes, usableBytes, areas, messages);
    }

    private StorageAreaUsage scanArea(StorageArea area, List<String> messages) {
        Path directory = layout.area(area);
        if (!Files.isDirectory(directory)) {
            return new StorageAreaUsage(area.apiName(), 0, 0);
        }
        long files = 0;
        long bytes = 0;
        boolean truncated = false;
        try (Stream<Path> stream = Files.walk(directory, MAX_WALK_DEPTH)) {
            Iterator<Path> iterator = stream.iterator();
            while (iterator.hasNext()) {
                Path path = iterator.next();
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                if (files >= maxScannedFiles) {
                    truncated = true;
                    break;
                }
                files++;
                try {
                    bytes += Files.size(path);
                } catch (IOException e) {
                    messages.add("Could not read size for a file in " + area.apiName());
                }
            }
        } catch (IOException e) {
            messages.add("Could not scan storage area " + area.apiName());
        }
        if (truncated) {
            messages.add("Storage scan for " + area.apiName() + " was truncated after " + maxScannedFiles + " files");
        }
        return new StorageAreaUsage(area.apiName(), files, bytes);
    }

    private static boolean probeWritable(Path root, List<String> messages) {
        try {
            Path probe = Files.createTempFile(root, ".forgex-write-probe-", ".tmp");
            Files.delete(probe);
            return true;
        } catch (IOException e) {
            messages.add("Storage root is not writable");
            return false;
        }
    }
}
