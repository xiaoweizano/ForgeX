package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
 * V2.2 community reviews (ADR-042): members rate installed packages (one review per account per
 * package), may delete their own review, and administrators moderate by removing any review.
 * Catalog summaries carry the aggregate rating; every change is audited.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CommunityReviewApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "reviews-admin-pw";
    private static final String MEMBER_PASSWORD = "reviews-member-pw";
    private static final String PROVIDER_ID = "org.forgex.auth.sa-token";
    private static final String TEMPLATE_ID = "org.forgex.template.java-basic";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "reviews-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void membersReviewPackagesAndAdministratorsModerate() throws Exception {
        Session admin = login("reviews-admin", ADMIN_PASSWORD);
        createMember("reviews-member-1");
        createMember("reviews-member-2");
        Session member1 = login("reviews-member-1", MEMBER_PASSWORD);
        Session member2 = login("reviews-member-2", MEMBER_PASSWORD);

        // Two members review the built-in provider.
        mockMvc.perform(put("/api/v1/providers/" + PROVIDER_ID + "/reviews")
                        .cookie(member1.cookie())
                        .header("X-CSRF-Token", member1.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rating", 5, "comment", "Great docs."))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.author").value("reviews-member-1"))
                .andExpect(jsonPath("$.data.rating").value(5))
                .andExpect(jsonPath("$.data.comment").value("Great docs."));
        mockMvc.perform(put("/api/v1/providers/" + PROVIDER_ID + "/reviews")
                        .cookie(member2.cookie())
                        .header("X-CSRF-Token", member2.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rating", 3))))
                .andExpect(status().isOk());

        // member1 replaces their review; still one review per account.
        mockMvc.perform(put("/api/v1/providers/" + PROVIDER_ID + "/reviews")
                        .cookie(member1.cookie())
                        .header("X-CSRF-Token", member1.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rating", 4, "comment", "Solid overall."))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rating").value(4));

        MvcResult list = mockMvc.perform(
                        get("/api/v1/providers/" + PROVIDER_ID + "/reviews").cookie(member1.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.count").value(2))
                .andExpect(jsonPath("$.data.summary.averageRating").value(3.5))
                .andReturn();
        JsonNode items = objectMapper
                .readTree(list.getResponse().getContentAsString())
                .path("data")
                .path("items");
        assertThat(items).hasSize(2);

        // Catalog summaries carry the aggregate rating.
        mockMvc.perform(get("/api/v1/providers").cookie(member1.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(PROVIDER_ID))
                .andExpect(jsonPath("$.data.items[0].reviewCount").value(2))
                .andExpect(jsonPath("$.data.items[0].averageRating").value(3.5));

        // Validation: rating bounds, comment length, unknown package, bad id shape.
        mockMvc.perform(put("/api/v1/providers/" + PROVIDER_ID + "/reviews")
                        .cookie(member1.cookie())
                        .header("X-CSRF-Token", member1.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rating", 0))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/providers/" + PROVIDER_ID + "/reviews")
                        .cookie(member1.cookie())
                        .header("X-CSRF-Token", member1.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rating", 6))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/providers/" + PROVIDER_ID + "/reviews")
                        .cookie(member1.cookie())
                        .header("X-CSRF-Token", member1.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rating", 4, "comment", "x".repeat(1001)))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/providers/org.example.missing/reviews")
                        .cookie(member1.cookie())
                        .header("X-CSRF-Token", member1.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rating", 4))))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/providers/Bad/reviews")
                        .cookie(member1.cookie())
                        .header("X-CSRF-Token", member1.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rating", 4))))
                .andExpect(status().isBadRequest());

        // Template reviews work the same way and surface on the template catalog.
        mockMvc.perform(put("/api/v1/templates/" + TEMPLATE_ID + "/reviews")
                        .cookie(member2.cookie())
                        .header("X-CSRF-Token", member2.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("rating", 5))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/templates")
                        .param("projectKind", "java-basic")
                        .cookie(member1.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(TEMPLATE_ID))
                .andExpect(jsonPath("$.data.items[0].reviewCount").value(1))
                .andExpect(jsonPath("$.data.items[0].averageRating").value(5.0));

        // A member deletes only their own review; deleting again is 404.
        mockMvc.perform(delete("/api/v1/providers/" + PROVIDER_ID + "/reviews")
                        .cookie(member2.cookie())
                        .header("X-CSRF-Token", member2.csrf()))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/providers/" + PROVIDER_ID + "/reviews")
                        .cookie(member2.cookie())
                        .header("X-CSRF-Token", member2.csrf()))
                .andExpect(status().isNotFound());

        // Moderation is administrator-only and audited.
        MvcResult reviewList = mockMvc.perform(
                        get("/api/v1/providers/" + PROVIDER_ID + "/reviews").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andReturn();
        String reviewId = objectMapper
                .readTree(reviewList.getResponse().getContentAsString())
                .path("data")
                .path("items")
                .get(0)
                .path("id")
                .asText();
        mockMvc.perform(delete("/api/v1/packages/reviews/" + reviewId)
                        .cookie(member1.cookie())
                        .header("X-CSRF-Token", member1.csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/packages/reviews/" + reviewId)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf()))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/packages/reviews/" + reviewId)
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/providers/" + PROVIDER_ID + "/reviews").cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.count").value(0))
                .andExpect(jsonPath("$.data.summary.averageRating").doesNotExist());

        // Every save, delete and moderation action is audited.
        mockMvc.perform(get("/api/v1/audit")
                        .param("eventType", "package.review.save")
                        .cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(4));
        mockMvc.perform(get("/api/v1/audit")
                        .param("eventType", "package.review.moderate")
                        .cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(1));
    }

    private void createMember(String username) throws Exception {
        Session admin = login("reviews-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", username, "password", MEMBER_PASSWORD, "role", "MEMBER"))))
                .andExpect(status().isCreated());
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
            Path root = Files.createTempDirectory("forgex-community-reviews-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}
