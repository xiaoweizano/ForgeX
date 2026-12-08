package dev.forgex.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * SECURITY.md §3 rate limits: generation requests are burst-limited (import limiting shares the
 * filter and limiter implementation). Over-limit requests receive HTTP 429 with the
 * RATE_LIMITED envelope.
 */
@SpringBootTest
@AutoConfigureMockMvc
class RateLimitIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();

    @Autowired
    MockMvc mockMvc;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add(
                "spring.datasource.url",
                () -> "jdbc:sqlite:"
                        + TEST_ROOT
                                .resolve("data/forgex.db")
                                .toAbsolutePath()
                                .toString()
                                .replace('\\', '/')
                        + "?busy_timeout=5000&foreign_keys=true");
        registry.add("forgex.runtime.mode", () -> "local");
        registry.add("forgex.rate-limit.generations-per-hour", () -> "2");
        registry.add("forgex.rate-limit.imports-per-hour", () -> "5");
    }

    @Test
    void generationBurstsBeyondTheLimitAreRejectedWith429() throws Exception {
        String invalidSpec = "{\"spec\":{\"schemaVersion\":\"1\"},\"acknowledgedWarnings\":[]}";
        // Both requests count against the cap (even the failing ones); the third is rejected.
        mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidSpec))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidSpec))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidSpec))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-ratelimit-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}
