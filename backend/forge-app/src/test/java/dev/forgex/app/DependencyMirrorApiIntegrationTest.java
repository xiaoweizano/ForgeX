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
 * V2.1 private dependency mirrors: administrators declare mirror repositories; the resolver freezes
 * them into new plans and generated projects receive them in their build files.
 */
@SpringBootTest
@AutoConfigureMockMvc
class DependencyMirrorApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final Path FIXTURE = fixture();
    private static final String ADMIN_PASSWORD = "mirror-admin-pw";
    private static final String MEMBER_PASSWORD = "mirror-member-pw";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "mirror-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void mirrorsAreConfiguredByAdministratorsAndInjectedIntoGeneratedBuilds() throws Exception {
        Session admin = login("mirror-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "mirror-member",
                                "password", MEMBER_PASSWORD,
                                "role", "MEMBER"))))
                .andExpect(status().isCreated());
        Session member = login("mirror-member", MEMBER_PASSWORD);

        // No mirrors by default; members may read them but not change them.
        mockMvc.perform(get("/api/v1/settings/dependency-mirrors").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
        mockMvc.perform(put("/api/v1/settings/dependency-mirrors")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mirrorsBody(List.of(Map.of("id", "acme", "url", "https://repo.acme.example/maven")))))
                .andExpect(status().isForbidden());

        // An administrator declares two mirrors; they come back sorted by id.
        mockMvc.perform(put("/api/v1/settings/dependency-mirrors")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mirrorsBody(List.of(
                                Map.of("id", "zeta", "url", "https://repo.zeta.example/maven"),
                                Map.of("id", "acme", "url", "https://repo.acme.example/repository/maven-public")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("acme"))
                .andExpect(jsonPath("$.data[0].url").value("https://repo.acme.example/repository/maven-public"))
                .andExpect(jsonPath("$.data[1].id").value("zeta"));

        // Invalid mirrors are rejected.
        putMirrors(admin, List.of(Map.of("id", "Bad_Id", "url", "https://repo.example/maven")))
                .andExpect(status().isBadRequest());
        putMirrors(admin, List.of(Map.of("id", "creds", "url", "https://user:pw@repo.example/maven")))
                .andExpect(status().isBadRequest());
        putMirrors(admin, List.of(Map.of("id", "ftp", "url", "ftp://repo.example/maven")))
                .andExpect(status().isBadRequest());
        putMirrors(
                        admin,
                        List.of(
                                Map.of("id", "dup", "url", "https://a.example/maven"),
                                Map.of("id", "dup", "url", "https://b.example/maven")))
                .andExpect(status().isBadRequest());

        // A generation created now carries the mirrors in its generated pom.xml.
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
        String pom = zipEntry(zip, "pom.xml");
        assertThat(pom).contains("<repositories>").contains("<pluginRepositories>");
        assertThat(pom)
                .contains("<id>acme</id>")
                .contains("<url>https://repo.acme.example/repository/maven-public</url>");
        assertThat(pom).contains("<id>zeta</id>").contains("<url>https://repo.zeta.example/maven</url>");

        // Every change is audited.
        mockMvc.perform(get("/api/v1/audit").cookie(admin.cookie()).param("eventType", "settings.dependency-mirrors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].eventType").value("settings.dependency-mirrors"));

        // Clearing the mirrors returns the list to empty.
        putMirrors(admin, List.of()).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/settings/dependency-mirrors").cookie(member.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    private org.springframework.test.web.servlet.ResultActions putMirrors(
            Session session, List<Map<String, String>> mirrors) throws Exception {
        return mockMvc.perform(put("/api/v1/settings/dependency-mirrors")
                .cookie(session.cookie())
                .header("X-CSRF-Token", session.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(mirrorsBody(mirrors)));
    }

    private String mirrorsBody(List<Map<String, String>> mirrors) throws Exception {
        return objectMapper.writeValueAsString(Map.of("mirrors", mirrors));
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
            Path root = Files.createTempDirectory("forgex-mirror-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}
