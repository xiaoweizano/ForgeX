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
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Sprint 3 resolver flows: capability taxonomy, compatibility catalog and the synchronous
 * resolve endpoint driven by the frozen example fixture.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ResolverIntegrationTest {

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
    }

    @Test
    void capabilitiesAreSeededAndFilterable() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/capabilities").param("size", "200"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.page.totalItems").value(36))
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        JsonNode authentication = null;
        for (JsonNode item : body.get("data").get("items")) {
            if ("authentication".equals(item.get("id").asText())) {
                authentication = item;
            }
        }
        assertThat(authentication).isNotNull();
        assertThat(
                        authentication.get("singlePrimary") == null
                                ? authentication
                                        .get("selection")
                                        .get("singlePrimary")
                                        .asBoolean()
                                : authentication
                                        .get("selection")
                                        .get("singlePrimary")
                                        .asBoolean())
                .isTrue();

        mockMvc.perform(get("/api/v1/capabilities").param("domain", "identity"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(1));

        mockMvc.perform(get("/api/v1/capabilities").param("status", "planned"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").isNumber());
    }

    @Test
    void compatibilityEndpointServesActiveCatalog() throws Exception {
        mockMvc.perform(get("/api/v1/compatibility"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.catalogVersion").value("2026.12.3"))
                .andExpect(jsonPath("$.data.platform.java.required").value("21"))
                .andExpect(jsonPath("$.data.platform.dotnet.supported[0]").value("10.x"))
                .andExpect(jsonPath("$.data.platform.dotnet.tested[0]").value("10.0.405"))
                .andExpect(jsonPath("$.data.platform.buildSystemPins.maven.supported[0]")
                        .value("3.9.x"))
                .andExpect(jsonPath("$.data.platform.buildSystemPins.gradle.tested[0]")
                        .value("8.14.2"))
                .andExpect(jsonPath("$.data.platform.buildSystemPins.npm.tested[0]")
                        .value("22.14.0"))
                .andExpect(jsonPath("$.data.platform.buildSystemPins.pip.supported[0]")
                        .value("3.12.x"))
                .andExpect(jsonPath("$.data.platform.buildSystemPins.go.supported[0]")
                        .value("1.22.x"))
                .andExpect(jsonPath("$.data.platform.buildSystemPins.dotnet.tested[0]")
                        .value("10.0.405"))
                .andExpect(jsonPath("$.data.artifacts.length()").isNumber());
    }

    @Test
    void resolveFixtureReturnsWarningPlanWithFeatureGap() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/generations/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resolveBody(null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.status").value("warning"))
                .andExpect(jsonPath("$.data.template.id").value("org.forgex.template.spring-boot-web"))
                .andExpect(jsonPath("$.data.template.version").value("1.0.0"))
                .andExpect(jsonPath("$.data.projectKind").value("spring-boot-web"))
                .andExpect(jsonPath("$.data.buildSystem").value("maven"))
                .andExpect(jsonPath("$.data.planHash").value(org.hamcrest.Matchers.matchesPattern("^[a-f0-9]{64}$")))
                .andExpect(jsonPath("$.data.diagnostics[?(@.code=='CAPABILITY_FEATURE_GAP')]")
                        .isNotEmpty())
                .andExpect(jsonPath("$.data.dependencies.length()").isNumber())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        JsonNode dependencies = body.get("data").get("dependencies");
        List<String> coordinates = new java.util.ArrayList<>();
        dependencies.forEach(
                dependency -> coordinates.add(dependency.get("groupId").asText() + ":"
                        + dependency.get("artifactId").asText() + ":"
                        + dependency.get("version").asText()));
        assertThat(coordinates)
                .contains(
                        "org.springframework.boot:spring-boot-starter-web:3.5.16",
                        "cn.dev33:sa-token-spring-boot3-starter:1.46.0");

        // Same request again resolves to the same plan hash (determinism, minus planId/createdAt).
        MvcResult second = mockMvc.perform(post("/api/v1/generations/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resolveBody(null)))
                .andExpect(status().isOk())
                .andReturn();
        String firstHash = body.get("data").get("planHash").asText();
        String secondHash = objectMapper
                .readTree(second.getResponse().getContentAsString())
                .get("data")
                .get("planHash")
                .asText();
        assertThat(secondHash).isEqualTo(firstHash);
    }

    @Test
    void resolveRejectsInvalidSpecWithViolations() throws Exception {
        mockMvc.perform(post("/api/v1/generations/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"spec\":{\"schemaVersion\":\"1\"}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.data.violations.length()").isNumber());
    }

    @Test
    void resolveBlockedWhenTemplateMissing() throws Exception {
        var yaml = new org.yaml.snakeyaml.Yaml();
        Map<String, Object> fixture = yaml.load(Files.readString(FIXTURE));
        Map<String, Object> template = (Map<String, Object>) fixture.get("template");
        template.put("id", "org.forgex.template.does-not-exist");

        mockMvc.perform(post("/api/v1/generations/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resolveBody(fixture)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("blocked"))
                .andExpect(jsonPath("$.data.diagnostics[0].code").value("TEMPLATE_NOT_FOUND"));
    }

    /** Loads the frozen YAML fixture and wraps it into a resolve request body. */
    private String resolveBody(Map<String, Object> specOverride) throws IOException {
        var yaml = new org.yaml.snakeyaml.Yaml();
        Map<String, Object> fixture = specOverride != null ? specOverride : yaml.load(Files.readString(FIXTURE));
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("spec", fixture);
        body.put("acknowledgedWarnings", java.util.List.of("CAPABILITY_FEATURE_GAP"));
        return objectMapper.writeValueAsString(body);
    }

    private static Path fixture() {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, "examples", "projects", "spring-boot-web-sa-token.yaml")
                .toAbsolutePath()
                .normalize();
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-resolver-it-");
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
