package dev.forgex.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StorageLayoutTest {

    @TempDir
    Path tempDir;

    @Test
    void initializesExpectedDirectories() throws Exception {
        Path root = tempDir.resolve("storage");
        StorageLayout layout = new StorageLayout(root);

        layout.initialize();

        assertThat(Files.isDirectory(root)).isTrue();
        assertThat(Files.isDirectory(root.resolve("packages/providers"))).isTrue();
        assertThat(Files.isDirectory(root.resolve("packages/templates"))).isTrue();
        assertThat(Files.isDirectory(root.resolve("generations/workspaces"))).isTrue();
        assertThat(Files.isDirectory(root.resolve("generations/artifacts"))).isTrue();
        assertThat(Files.isDirectory(root.resolve("backups"))).isTrue();
        assertThat(Files.isDirectory(root.resolve("logs"))).isTrue();
    }

    @Test
    void rejectsRootThatIsAFile() throws Exception {
        Path root = tempDir.resolve("file");
        Files.writeString(root, "not a directory");

        assertThatThrownBy(() -> new StorageLayout(root).initialize())
                .isInstanceOf(StorageInitializationException.class)
                .hasMessageContaining("not a directory");
    }

    @Test
    void resolveWithinAcceptsSafeStorageKeys() throws Exception {
        Path base = tempDir.resolve("base");
        Files.createDirectories(base);

        Path resolved = StoragePaths.resolveWithin(base, "packages/providers/pkg-1.zip");

        assertThat(resolved).isEqualTo(base.resolve("packages/providers/pkg-1.zip"));
    }

    @Test
    void resolveWithinRejectsTraversalAndAbsoluteKeys() {
        Path base = tempDir.resolve("base");

        assertThatThrownBy(() -> StoragePaths.resolveWithin(base, "../escape.zip"))
                .isInstanceOf(UnsafeStoragePathException.class);
        assertThatThrownBy(() -> StoragePaths.resolveWithin(base, "a/../../escape.zip"))
                .isInstanceOf(UnsafeStoragePathException.class);
        assertThatThrownBy(() -> StoragePaths.resolveWithin(base, "/etc/passwd"))
                .isInstanceOf(UnsafeStoragePathException.class);
        assertThatThrownBy(() -> StoragePaths.resolveWithin(base, "C:/Windows/system.ini"))
                .isInstanceOf(UnsafeStoragePathException.class);
        assertThatThrownBy(() -> StoragePaths.resolveWithin(base, "a\\b"))
                .isInstanceOf(UnsafeStoragePathException.class);
        assertThatThrownBy(() -> StoragePaths.resolveWithin(base, "a//b"))
                .isInstanceOf(UnsafeStoragePathException.class);
        assertThatThrownBy(() -> StoragePaths.resolveWithin(base, "folder/"))
                .isInstanceOf(UnsafeStoragePathException.class);
        assertThatThrownBy(() -> StoragePaths.resolveWithin(base, "./file"))
                .isInstanceOf(UnsafeStoragePathException.class);
        assertThat(StoragePaths.resolveWithin(base, "file")).isEqualTo(base.resolve("file"));
    }
}
