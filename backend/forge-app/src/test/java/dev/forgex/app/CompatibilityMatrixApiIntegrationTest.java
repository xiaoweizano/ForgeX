package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.core.security.PasswordHashes;
import jakarta.servlet.http.Cookie;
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
 * V2.1 organization-level compatibility matrix: organization Java/build-system bounds and
 * per-dependency version ranges are enforced by the resolver on top of the catalog.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CompatibilityMatrixApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final Path FIXTURE = fixture();
    private static final String ADMIN_PASSWORD = "matrix-admin-pw";
    private static final String MEMBER_PASSWORD = "matrix-member-pw";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "matrix-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void organizationMatrixBoundsResolutions() throws Exception {
        Session admin = login("matrix-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "matrix-member",
                                "password", MEMBER_PASSWORD,
                                "role", "MEMBER"))))
                .andExpect(status().isCreated());
        Session member = login("matrix-member", MEMBER_PASSWORD);

        // Default matrix: every catalog pin is compliant and the resolver is not restricted.
        mockMvc.perform(get("/api/v1/settings/compatibility-matrix").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.catalogVersion").isNotEmpty())
                .andExpect(jsonPath("$.data.allowedJava").isEmpty())
                .andExpect(jsonPath("$.data.allowedBuildSystems").isEmpty())
                .andExpect(jsonPath("$.data.artifacts[0].compliant").value(true));
        assertThat(resolve(member).path("status").asText()).isNotEqualTo("blocked");

        // Members cannot change the matrix.
        mockMvc.perform(put("/api/v1/settings/compatibility-matrix")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(matrixBody(List.of("21"), List.of("maven"), Map.of(), List.of())))
                .andExpect(status().isForbidden());

        // Java bounds reject other Java versions.
        putMatrix(admin, List.of("17"), List.of(), Map.of(), List.of()).andExpect(status().isOk());
        JsonNode blockedJava = resolve(member);
        assertThat(blockedJava.path("status").asText()).isEqualTo("blocked");
        assertThat(codes(blockedJava)).contains("ORG_JAVA_NOT_ALLOWED");

        // Build-system bounds reject other build systems.
        putMatrix(admin, List.of(), List.of("gradle"), Map.of(), List.of()).andExpect(status().isOk());
        JsonNode blockedBuild = resolve(member);
        assertThat(blockedBuild.path("status").asText()).isEqualTo("blocked");
        assertThat(codes(blockedBuild)).contains("ORG_BUILD_SYSTEM_NOT_ALLOWED");

        // Dependency ranges reject catalogued versions outside the organization range.
        putMatrix(admin, List.of(), List.of(), Map.of("spring-boot-starter-web", "4.x"), List.of())
                .andExpect(status().isOk());
        JsonNode blockedDependency = resolve(member);
        assertThat(blockedDependency.path("status").asText()).isEqualTo("blocked");
        assertThat(codes(blockedDependency)).contains("ORG_DEPENDENCY_NOT_ALLOWED");

        // A matching matrix (Java 21, Maven, 3.5.x starter-web) resolves cleanly.
        putMatrix(admin, List.of("21"), List.of("maven"), Map.of("spring-boot-starter-web", "3.5.x"), List.of())
                .andExpect(status().isOk());
        assertThat(resolve(member).path("status").asText()).isNotEqualTo("blocked");

        MvcResult matrixResult = mockMvc.perform(
                        get("/api/v1/settings/compatibility-matrix").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode matrix = objectMapper
                .readTree(matrixResult.getResponse().getContentAsString())
                .path("data");
        assertThat(matrix.path("allowedJava").get(0).asText()).isEqualTo("21");
        assertThat(matrix.path("allowedBuildSystems").get(0).asText()).isEqualTo("maven");
        assertThat(matrix.path("dependencyRanges")
                        .path("spring-boot-starter-web")
                        .asText())
                .isEqualTo("3.5.x");
        boolean compliant = false;
        for (JsonNode artifact : matrix.path("artifacts")) {
            if ("spring-boot-starter-web".equals(artifact.path("key").asText())) {
                compliant = artifact.path("compliant").asBoolean();
                assertThat(artifact.path("orgRange").asText()).isEqualTo("3.5.x");
            }
        }
        assertThat(compliant).isTrue();

        // Invalid bounds, unknown catalog keys and malformed ranges are rejected.
        putMatrix(admin, List.of("21!"), List.of(), Map.of(), List.of()).andExpect(status().isBadRequest());
        putMatrix(admin, List.of(), List.of("bazel"), Map.of(), List.of()).andExpect(status().isBadRequest());
        putMatrix(admin, List.of(), List.of(), Map.of("not-a-catalog-key", "*"), List.of())
                .andExpect(status().isBadRequest());
        putMatrix(admin, List.of(), List.of(), Map.of("spring-boot-starter-web", "[1.0,2.0)"), List.of())
                .andExpect(status().isBadRequest());
        putMatrix(admin, List.of(), List.of(), Map.of(), List.of("Bad Family")).andExpect(status().isBadRequest());

        // Whole project families can be blocked (V3.0, ADR-044).
        putMatrix(admin, List.of(), List.of(), Map.of(), List.of("spring-boot-web"))
                .andExpect(status().isOk());
        JsonNode blockedFamily = resolve(member);
        assertThat(blockedFamily.path("status").asText()).isEqualTo("blocked");
        assertThat(codes(blockedFamily)).contains("ORG_PROJECT_FAMILY_NOT_ALLOWED");
        MvcResult familyResult = mockMvc.perform(
                        get("/api/v1/settings/compatibility-matrix").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper
                        .readTree(familyResult.getResponse().getContentAsString())
                        .path("data")
                        .path("blockedFamilies")
                        .toString())
                .contains("spring-boot-web");

        // Every change is audited.
        mockMvc.perform(get("/api/v1/audit").cookie(admin.cookie()).param("eventType", "settings.compatibility-matrix"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].eventType").value("settings.compatibility-matrix"));

        // Clearing the matrix restores unrestricted resolution.
        putMatrix(admin, List.of(), List.of(), Map.of(), List.of()).andExpect(status().isOk());
        assertThat(resolve(member).path("status").asText()).isNotEqualTo("blocked");
    }

    private org.springframework.test.web.servlet.ResultActions putMatrix(
            Session session,
            List<String> java,
            List<String> buildSystems,
            Map<String, String> ranges,
            List<String> blockedFamilies)
            throws Exception {
        return mockMvc.perform(put("/api/v1/settings/compatibility-matrix")
                .cookie(session.cookie())
                .header("X-CSRF-Token", session.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(matrixBody(java, buildSystems, ranges, blockedFamilies)));
    }

    private String matrixBody(
            List<String> java, List<String> buildSystems, Map<String, String> ranges, List<String> blockedFamilies)
            throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "allowedJava",
                java,
                "allowedBuildSystems",
                buildSystems,
                "dependencyRanges",
                ranges,
                "blockedFamilies",
                blockedFamilies));
    }

    private JsonNode resolve(Session session) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/generations/resolve")
                        .cookie(session.cookie())
                        .header("X-CSRF-Token", session.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"spec\":" + specJson() + "}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private static String codes(JsonNode outcome) {
        StringBuilder codes = new StringBuilder();
        outcome.path("diagnostics")
                .forEach(diagnostic ->
                        codes.append(diagnostic.path("code").asText()).append(' '));
        return codes.toString();
    }

    private String specJson() throws Exception {
        var yaml = new org.yaml.snakeyaml.Yaml();
        Object spec = yaml.load(Files.readString(FIXTURE));
        return objectMapper.writeValueAsString(spec);
    }

    private Session login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return new Session(
                result.getResponse().getCookie("FORGEX_SESSION"),
                body.path("data").path("csrfToken").asText());
    }

    private record Session(Cookie cookie, String csrf) {}

    private static Path fixture() {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, "examples", "projects", "spring-boot-web-sa-token.yaml")
                .toAbsolutePath()
                .normalize();
    }

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-matrix-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}
