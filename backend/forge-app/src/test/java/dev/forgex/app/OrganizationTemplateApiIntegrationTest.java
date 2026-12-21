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
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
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
 * V2.1 custom organization templates: administrators define files every generated project
 * receives; rendered with the project model and frozen into new plans.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrganizationTemplateApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final Path FIXTURE = fixture();
    private static final String ADMIN_PASSWORD = "orgtpl-admin-pw";
    private static final String MEMBER_PASSWORD = "orgtpl-member-pw";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "orgtpl-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void organizationTemplateFilesAreRenderedIntoGeneratedProjects() throws Exception {
        Session admin = login("orgtpl-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "orgtpl-member",
                                "password", MEMBER_PASSWORD,
                                "role", "MEMBER"))))
                .andExpect(status().isCreated());
        Session member = login("orgtpl-member", MEMBER_PASSWORD);

        // Empty by default; members can read but not change the organization template.
        mockMvc.perform(get("/api/v1/settings/organization-template").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.files").isEmpty());
        mockMvc.perform(put("/api/v1/settings/organization-template")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(templateBody(List.of(Map.of("path", "docs/CODEOWNERS", "content", "x")))))
                .andExpect(status().isForbidden());

        // Administrators define two organization files (sorted by path).
        putTemplate(
                        admin,
                        List.of(
                                Map.of("path", "docs/CODEOWNERS", "content", "* @acme/${project.artifactId}\n"),
                                Map.of("path", "LICENSE.acme", "content", "${project.groupId} proprietary license\n")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.files[0].path").value("LICENSE.acme"))
                .andExpect(jsonPath("$.data.files[1].path").value("docs/CODEOWNERS"));
        mockMvc.perform(get("/api/v1/settings/organization-template").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.files.length()").value(2));

        // Unsafe paths and empty content are rejected.
        putTemplate(admin, List.of(Map.of("path", "../escape.txt", "content", "x")))
                .andExpect(status().isBadRequest());
        putTemplate(admin, List.of(Map.of("path", "empty.txt", "content", "  ")))
                .andExpect(status().isBadRequest());

        // A generation created now carries both organization files, rendered with the project model.
        MvcResult created = mockMvc.perform(post("/api/v1/generations")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(generationBody()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andReturn();
        String jobId = objectMapper
                .readTree(created.getResponse().getContentAsString())
                .path("data")
                .path("id")
                .asText();
        byte[] zip = mockMvc.perform(
                        get("/api/v1/generations/" + jobId + "/download").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        assertThat(zipEntry(zip, "docs/CODEOWNERS")).isEqualTo("* @acme/demo-service\n");
        assertThat(zipEntry(zip, "LICENSE.acme")).isEqualTo("com.acme proprietary license\n");

        // Every change is audited.
        mockMvc.perform(get("/api/v1/audit")
                        .cookie(admin.cookie())
                        .param("eventType", "settings.organization-template"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].eventType").value("settings.organization-template"));

        // Clearing the template returns the list to empty.
        putTemplate(admin, List.of()).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/settings/organization-template").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.files").isEmpty());
    }

    private org.springframework.test.web.servlet.ResultActions putTemplate(
            Session session, List<Map<String, String>> files) throws Exception {
        return mockMvc.perform(put("/api/v1/settings/organization-template")
                .cookie(session.cookie())
                .header("X-CSRF-Token", session.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(templateBody(files)));
    }

    private String templateBody(List<Map<String, String>> files) throws Exception {
        return objectMapper.writeValueAsString(Map.of("files", files));
    }

    private String generationBody() throws Exception {
        var yaml = new org.yaml.snakeyaml.Yaml();
        Object spec = yaml.load(Files.readString(FIXTURE));
        Map<String, Object> body = new HashMap<>();
        body.put("spec", spec);
        body.put("acknowledgedWarnings", List.of("CAPABILITY_FEATURE_GAP"));
        return objectMapper.writeValueAsString(body);
    }

    private static String zipEntry(byte[] zip, String name) throws IOException {
        try (ZipInputStream stream = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = stream.getNextEntry()) != null) {
                if (name.equals(entry.getName())) {
                    return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        throw new AssertionError("ZIP entry not found: " + name);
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
            Path root = Files.createTempDirectory("forgex-org-template-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}
