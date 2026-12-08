package dev.forgex.app;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** ForgeX platform entry point. */
@SpringBootApplication(scanBasePackages = "dev.forgex")
@ConfigurationPropertiesScan(basePackages = "dev.forgex")
public class ForgeXApplication {

    public static void main(String[] args) {
        prepareStorageRoot();
        SpringApplication.run(ForgeXApplication.class, args);
    }

    /**
     * Creates the storage root before the SQLite DataSource is initialized.
     *
     * <p>The full layout is created again (idempotently) by the {@code StorageLayout} bean. Only the
     * root needs to exist this early so SQLite can create its database file.
     */
    private static void prepareStorageRoot() {
        String configured = System.getProperty("forgex.storage.root");
        if (configured == null || configured.isBlank()) {
            configured = System.getenv()
                    .getOrDefault("FORGEX_STORAGE_ROOT", System.getenv().getOrDefault("FORGEX_DATA_DIR", "./data"));
        }
        Path root = Path.of(configured).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new IllegalStateException("Could not create the ForgeX storage root", e);
        }
    }
}
