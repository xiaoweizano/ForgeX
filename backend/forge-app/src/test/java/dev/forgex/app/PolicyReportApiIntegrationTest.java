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
 * V2.1 policy compliance report: the report evaluates the same policy checks the resolver applies —
 * enabled packages and every catalog artifact — and lists violations with stable diagnostic codes.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PolicyReportApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "report-admin-pw";
    private static final String MEMBER_PASSWORD = "report-member-pw";
    private static final String TEMPLATE_ID = "org.forgex.template.spring-boot-web";
    private static final String PROVIDER_ID = "org.forgex.auth.sa-token";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "report-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void reportEvaluatesEnabledPackagesAndCatalogDependenciesAgainstThePolicy() throws Exception {
        Session admin = login("report-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "report-member",
                                "password", MEMBER_PASSWORD,
                                "role", "MEMBER"))))
                .andExpect(status().isCreated());
        Session member = login("report-member", MEMBER_PASSWORD);

        // Without a policy everything is compliant; members can read the report.
        JsonNode open = report(member);
        assertThat(open.path("policyEnabled").asBoolean()).isFalse();
        assertThat(open.path("providers").path("total").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(open.path("providers").path("blocked").asInt()).isZero();
        assertThat(open.path("templates").path("total").asInt()).isGreaterThanOrEqualTo(2);
        assertThat(open.path("templates").path("blocked").asInt()).isZero();
        assertThat(open.path("dependencies").path("total").asInt()).isGreaterThan(10);
        assertThat(open.path("dependencies").path("blocked").asInt()).isZero();
        assertThat(open.path("violations")).isEmpty();

        // Package and dependency allowlists mark everything outside them as violations.
        putPolicy(
                        admin,
                        Map.of(PROVIDER_ID, "*"),
                        Map.of(TEMPLATE_ID, "*"),
                        Map.of("spring-boot-starter-web", "*"),
                        java.util.List.of("Apache-2.0"))
                .andExpect(status().isOk());
        JsonNode allowlisted = report(admin);
        assertThat(allowlisted.path("policyEnabled").asBoolean()).isTrue();
        assertThat(allowlisted.path("providers").path("blocked").asInt()).isZero();
        assertThat(allowlisted.path("templates").path("approved").asInt()).isEqualTo(1);
        // The seeded Kotlin, Node, Python and Go templates are not on the allowlist and join the blocked bucket.
        assertThat(allowlisted.path("templates").path("blocked").asInt()).isEqualTo(5);
        assertThat(allowlisted.path("dependencies").path("approved").asInt()).isEqualTo(1);
        assertThat(allowlisted.path("dependencies").path("blocked").asInt())
                .isEqualTo(allowlisted.path("dependencies").path("total").asInt() - 1);
        assertThat(violationCodes(allowlisted)).contains("TEMPLATE_NOT_APPROVED", "DEPENDENCY_NOT_APPROVED");
        assertThat(allowlisted.toString()).contains("org.forgex.template.java-basic");

        // A license-only policy flags catalog artifacts under other licenses with LICENSE_NOT_APPROVED.
        putPolicy(admin, Map.of(), Map.of(), Map.of(), java.util.List.of("Apache-2.0"))
                .andExpect(status().isOk());
        JsonNode licensed = report(admin);
        JsonNode dependencies = licensed.path("dependencies");
        assertThat(dependencies.path("blocked").asInt()).isGreaterThan(0);
        assertThat(dependencies.path("approved").asInt()).isGreaterThan(0);
        int apachePins = 0;
        for (JsonNode item : licensed.path("items")) {
            if ("dependency".equals(item.path("kind").asText())
                    && "Apache-2.0".equals(item.path("license").asText())) {
                apachePins++;
                assertThat(item.path("approved").asBoolean()).isTrue();
            }
        }
        assertThat(dependencies.path("approved").asInt()).isEqualTo(apachePins);
        assertThat(violationCodes(licensed)).contains("LICENSE_NOT_APPROVED").doesNotContain("DEPENDENCY_NOT_APPROVED");

        // Clearing the policy restores a clean report.
        putPolicy(admin, Map.of(), Map.of(), Map.of(), java.util.List.of()).andExpect(status().isOk());
        JsonNode cleared = report(member);
        assertThat(cleared.path("policyEnabled").asBoolean()).isFalse();
        assertThat(cleared.path("violations")).isEmpty();
    }

    private org.springframework.test.web.servlet.ResultActions putPolicy(
            Session session,
            Map<String, String> providers,
            Map<String, String> templates,
            Map<String, String> dependencies,
            java.util.List<String> allowedLicenses)
            throws Exception {
        return mockMvc.perform(put("/api/v1/settings/package-policy")
                .cookie(session.cookie())
                .header("X-CSRF-Token", session.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "providers", providers,
                        "templates", templates,
                        "dependencies", dependencies,
                        "allowedLicenses", allowedLicenses))));
    }

    private JsonNode report(Session session) throws Exception {
        MvcResult result = mockMvc.perform(
                        get("/api/v1/settings/package-policy/report").cookie(session.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.policyEnabled").isBoolean())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private static String violationCodes(JsonNode report) {
        StringBuilder codes = new StringBuilder();
        report.path("violations")
                .forEach(item -> codes.append(item.path("code").asText()).append(' '));
        return codes.toString();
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

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-policy-report-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}
