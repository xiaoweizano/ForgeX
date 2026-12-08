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

@SpringBootTest
@AutoConfigureMockMvc
class ServerModeGuardIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();

    @Autowired
    MockMvc mockMvc;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.allow-unauthenticated-server-mode", () -> "false");
    }

    @Test
    void serverModeExposesHealthButFailsClosedElsewhere() throws Exception {
        mockMvc.perform(get("/api/v1/system/health")).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/system/info"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVER_MODE_NOT_READY"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());

        mockMvc.perform(get("/api/v1/settings"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVER_MODE_NOT_READY"));

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVER_MODE_NOT_READY"));
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-server-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }
}
