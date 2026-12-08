package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Real build verification: generates the fixture project, then runs Maven against it in a
 * disposable workspace. Opt-in via {@code FORGEX_IT_BUILD_VERIFY=true} because it needs a working
 * Maven repository network; it is exercised manually and in network-enabled CI.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "FORGEX_IT_BUILD_VERIFY", matches = "true")
class BuildVerificationIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final Path FIXTURE = fixture();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "local");
        registry.add("forgex.build.verification.timeout-seconds", () -> "600");
        // Optional overrides so the test can use an environment Maven + repository mirror.
        registry.add(
                "forgex.build.verification.maven", () -> System.getProperty("forgex.build.verification.maven", "mvn"));
        registry.add(
                "forgex.build.verification.maven-settings",
                () -> System.getProperty("forgex.build.verification.maven-settings", ""));
    }

    @Test
    void verifiesGeneratedProjectWithMaven() throws Exception {
        String jobId = createCompletedJob();

        MvcResult verification = mockMvc.perform(post("/api/v1/generations/" + jobId + "/verify-build"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value(org.hamcrest.Matchers.anything()))
                .andExpect(jsonPath("$.data.exitCode").value(0))
                .andExpect(jsonPath("$.data.commandProfile").value("mvn -B -ntp -DskipTests package"))
                .andReturn();

        JsonNode data = objectMapper
                .readTree(verification.getResponse().getContentAsString())
                .get("data");
        assertThat(data.get("logExcerpt").asText()).contains("BUILD SUCCESS");
        assertThat(data.get("durationMs").asLong()).isPositive();

        mockMvc.perform(get("/api/v1/generations/" + jobId + "/build-verification"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PASSED"));
    }

    private String createCompletedJob() throws Exception {
        var yaml = new org.yaml.snakeyaml.Yaml();
        @SuppressWarnings("unchecked")
        Map<String, Object> spec = yaml.load(Files.readString(FIXTURE));
        MvcResult created = mockMvc.perform(post("/api/v1/generations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("spec", spec))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andReturn();
        return objectMapper
                .readTree(created.getResponse().getContentAsString())
                .get("data")
                .get("id")
                .asText();
    }

    private static Path fixture() {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, "examples", "projects", "spring-boot-web-sa-token.yaml")
                .toAbsolutePath()
                .normalize();
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-build-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create build verification test storage", e);
        }
    }

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }
}
