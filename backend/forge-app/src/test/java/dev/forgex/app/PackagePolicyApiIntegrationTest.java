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
 * V2.0 approved package policies: administrators allowlist packages (with version ranges) and the
 * resolver blocks unapproved template/provider selections; members can read but not edit the policy.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PackagePolicyApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final Path FIXTURE = fixture();
    private static final String ADMIN_PASSWORD = "policy-admin-pw";
    private static final String MEMBER_PASSWORD = "policy-member-pw";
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
        registry.add("forgex.security.admin-username", () -> "policy-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void policyAllowlistsPackagesAndBlocksUnapprovedResolutions() throws Exception {
        Session admin = login("policy-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "policy-member",
                                "password", MEMBER_PASSWORD,
                                "role", "MEMBER"))))
                .andExpect(status().isCreated());
        Session member = login("policy-member", MEMBER_PASSWORD);

        mockMvc.perform(get("/api/v1/settings/package-policy").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));
        assertThat(resolve(member).path("status").asText()).isNotEqualTo("blocked");

        // An allowlist covering the template and provider keeps resolution valid.
        putPolicy(admin, Map.of(PROVIDER_ID, "*"), Map.of(TEMPLATE_ID, "1.x")).andExpect(status().isOk());
        assertThat(resolve(member).path("status").asText()).isNotEqualTo("blocked");

        // A provider outside the approved range is blocked with the stable diagnostic code.
        putPolicy(admin, Map.of(PROVIDER_ID, "2.x"), Map.of()).andExpect(status().isOk());
        JsonNode blockedProvider = resolve(member);
        assertThat(blockedProvider.path("status").asText()).isEqualTo("blocked");
        assertThat(codes(blockedProvider)).contains("PROVIDER_NOT_APPROVED");

        // A non-empty template allowlist that omits the selected template blocks it as well.
        putPolicy(admin, Map.of(), Map.of("org.forgex.template.java-basic", "*"))
                .andExpect(status().isOk());
        JsonNode unlistedTemplate = resolve(member);
        assertThat(unlistedTemplate.path("status").asText()).isEqualTo("blocked");
        assertThat(codes(unlistedTemplate)).contains("TEMPLATE_NOT_APPROVED");
        assertThat(unlistedTemplate.toString()).contains("not approved");

        // Template versions outside the approved range are blocked too.
        putPolicy(admin, Map.of(), Map.of(TEMPLATE_ID, "2.x")).andExpect(status().isOk());
        JsonNode blockedTemplate = resolve(member);
        assertThat(blockedTemplate.path("status").asText()).isEqualTo("blocked");
        assertThat(codes(blockedTemplate)).contains("TEMPLATE_NOT_APPROVED");

        // Dependency allowlists apply to every resolved catalogued dependency.
        putPolicy(admin, Map.of(), Map.of(), Map.of("spring-boot-starter-web", "*"), List.of())
                .andExpect(status().isOk());
        JsonNode blockedDependency = resolve(member);
        assertThat(blockedDependency.path("status").asText()).isEqualTo("blocked");
        assertThat(codes(blockedDependency)).contains("DEPENDENCY_NOT_APPROVED");

        // License allowlists gate packages and dependencies alike.
        putPolicy(admin, Map.of(), Map.of(), Map.of(), List.of("GPL-3.0")).andExpect(status().isOk());
        JsonNode blockedLicense = resolve(member);
        assertThat(blockedLicense.path("status").asText()).isEqualTo("blocked");
        assertThat(codes(blockedLicense)).contains("LICENSE_NOT_APPROVED");

        putPolicy(admin, Map.of(), Map.of(), Map.of(), List.of("Apache-2.0")).andExpect(status().isOk());
        assertThat(resolve(member).path("status").asText()).isNotEqualTo("blocked");
        mockMvc.perform(get("/api/v1/settings/package-policy").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.allowedLicenses[0]").value("Apache-2.0"));

        // Unknown packages, blank and malformed ranges are rejected on write.
        putPolicy(admin, Map.of("org.example.unknown", "*"), Map.of()).andExpect(status().isBadRequest());
        putPolicy(admin, Map.of(PROVIDER_ID, " "), Map.of()).andExpect(status().isBadRequest());
        putPolicy(admin, Map.of(), Map.of(TEMPLATE_ID, "[1.0,2.0)")).andExpect(status().isBadRequest());
        putPolicy(admin, Map.of(), Map.of(), Map.of("not-a-catalog-key", "*"), List.of())
                .andExpect(status().isBadRequest());
        putPolicy(admin, Map.of(), Map.of(), Map.of("spring-boot-starter-web", "[1.0,2.0)"), List.of())
                .andExpect(status().isBadRequest());
        putPolicy(admin, Map.of(), Map.of(), Map.of(), List.of("bad license")).andExpect(status().isBadRequest());

        // Members may read the policy but never change it.
        mockMvc.perform(put("/api/v1/settings/package-policy")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(policyBody(Map.of(), Map.of())))
                .andExpect(status().isForbidden());

        // Every change is audited.
        mockMvc.perform(get("/api/v1/audit").cookie(admin.cookie()).param("eventType", "settings.package-policy"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].eventType").value("settings.package-policy"));

        // Clearing the policy restores unrestricted resolution.
        putPolicy(admin, Map.of(), Map.of()).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/settings/package-policy").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));
        assertThat(resolve(member).path("status").asText()).isNotEqualTo("blocked");
    }

    private org.springframework.test.web.servlet.ResultActions putPolicy(
            Session session, Map<String, String> providers, Map<String, String> templates) throws Exception {
        return putPolicy(session, providers, templates, Map.of(), List.of());
    }

    private org.springframework.test.web.servlet.ResultActions putPolicy(
            Session session,
            Map<String, String> providers,
            Map<String, String> templates,
            Map<String, String> dependencies,
            List<String> allowedLicenses)
            throws Exception {
        return mockMvc.perform(put("/api/v1/settings/package-policy")
                .cookie(session.cookie())
                .header("X-CSRF-Token", session.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(policyBody(providers, templates, dependencies, allowedLicenses)));
    }

    private String policyBody(Map<String, String> providers, Map<String, String> templates) throws Exception {
        return policyBody(providers, templates, Map.of(), List.of());
    }

    private String policyBody(
            Map<String, String> providers,
            Map<String, String> templates,
            Map<String, String> dependencies,
            List<String> allowedLicenses)
            throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "providers", providers,
                "templates", templates,
                "dependencies", dependencies,
                "allowedLicenses", allowedLicenses));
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
            Path root = Files.createTempDirectory("forgex-policy-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}
