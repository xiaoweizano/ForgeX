package dev.forgex.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * V3.0 (ADR-044): project families are derived from the active compatibility catalog —
 * {@code GET /api/v1/compatibility/project-families} lists them authoritatively and the catalog
 * {@code projectKind} filter accepts exactly those families.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ProjectFamilyCatalogApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();

    @Autowired
    MockMvc mockMvc;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "local");
    }

    @Test
    void projectFamiliesComeFromTheCatalogAndDriveKindValidation() throws Exception {
        // The directory lists every catalog family with its catalog-driven build command.
        mockMvc.perform(get("/api/v1/compatibility/project-families"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(15))
                .andExpect(jsonPath("$.data[?(@.id == 'kotlin-gradle-service')].buildSystem")
                        .value("gradle"))
                .andExpect(jsonPath("$.data[?(@.id == 'kotlin-gradle-service')].status")
                        .value("verified"))
                .andExpect(jsonPath("$.data[?(@.id == 'node-ts-service')].buildSystem")
                        .value("npm"))
                .andExpect(jsonPath("$.data[?(@.id == 'node-ts-service')].buildCommand[0]")
                        .value("npm"))
                .andExpect(jsonPath("$.data[?(@.id == 'node-ts-event-service')].buildSystem")
                        .value("npm"))
                .andExpect(jsonPath("$.data[?(@.id == 'node-ts-event-service')].status")
                        .value("verified"))
                .andExpect(jsonPath("$.data[?(@.id == 'web-typescript-app')].buildSystem")
                        .value("npm"))
                .andExpect(jsonPath("$.data[?(@.id == 'web-typescript-app')].status")
                        .value("verified"))
                .andExpect(jsonPath("$.data[?(@.id == 'dotnet-web-api')].buildSystem")
                        .value("dotnet"))
                .andExpect(
                        jsonPath("$.data[?(@.id == 'dotnet-web-api')].status").value("verified"))
                .andExpect(jsonPath("$.data[?(@.id == 'python-pytest-service')].buildSystem")
                        .value("pip"))
                .andExpect(jsonPath("$.data[?(@.id == 'python-pytest-service')].buildCommand[0]")
                        .value("python"))
                .andExpect(jsonPath("$.data[?(@.id == 'go-http-service')].buildSystem")
                        .value("go"))
                .andExpect(jsonPath("$.data[?(@.id == 'go-http-service')].buildCommand[1]")
                        .value("test"))
                .andExpect(jsonPath("$.data[?(@.id == 'spring-boot-web')].buildCommand[0]")
                        .value("mvn"));

        // The catalog filter accepts catalog families and rejects unknown ones.
        mockMvc.perform(get("/api/v1/templates").param("projectKind", "kotlin-gradle-service"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value("org.forgex.template.kotlin-gradle-service"));
        mockMvc.perform(get("/api/v1/templates").param("projectKind", "java-basic"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/templates").param("projectKind", "not-a-family"))
                .andExpect(status().isBadRequest());
    }

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-project-families-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}
