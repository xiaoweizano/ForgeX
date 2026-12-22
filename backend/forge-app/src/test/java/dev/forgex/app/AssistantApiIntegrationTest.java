package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import dev.forgex.core.security.PasswordHashes;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * V3.1 assistant API (ADR-045), end to end: without an endpoint the assistant stays off; an
 * administrator configures an OpenAI-compatible endpoint (a local stub LLM); a member's
 * requirements produce a schema-validated suggestion with a dry-run resolver verdict; the audit
 * records metadata and a prompt hash but never the requirements text.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class AssistantApiIntegrationTest {

    private static final Path TEST_ROOT = createTestRoot();
    private static final String ADMIN_PASSWORD = "assistant-admin-pw";
    private static final String MEMBER_PASSWORD = "assistant-member-pw";
    private static final String GOOD_SUGGESTION =
            "{\"familyId\":\"spring-boot-web\",\"capabilities\":[{\"capabilityId\":\"authentication\","
                    + "\"providerId\":\"org.forgex.auth.sa-token\",\"versionRange\":\"1.0.0\","
                    + "\"reason\":\"fits\"}],\"notes\":\"standard choice\"}";

    private static HttpServer llmStub;

    private static final String EXPLANATION = "This project generates a Spring Boot web application with "
            + "Sa-Token authentication; the capability gap warning means login/logout need a provider upgrade.";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @LocalServerPort
    int port;

    @BeforeAll
    static void startLlmStub() throws IOException {
        llmStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        llmStub.createContext("/v1/chat/completions", exchange -> {
            String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            // Explain calls ask for prose over a plan summary; propose calls ask for a suggestion.
            boolean isExplain = request.contains("PROJECT PLAN SUMMARY");
            String content = isExplain
                    ? com.fasterxml.jackson.databind.node.TextNode.valueOf(EXPLANATION)
                            .toString()
                    : com.fasterxml.jackson.databind.node.TextNode.valueOf(GOOD_SUGGESTION)
                            .toString();
            String body = "{\"choices\":[{\"message\":{\"content\":" + content + "}}]}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
            exchange.close();
        });
        llmStub.start();
    }

    @AfterAll
    static void stopLlmStub() {
        llmStub.stop(0);
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(TEST_ROOT.resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "server");
        registry.add("forgex.security.admin-username", () -> "assistant-admin");
        registry.add("forgex.security.admin-password-hash", () -> PasswordHashes.hash(ADMIN_PASSWORD));
        registry.add("forgex.security.secure-cookies", () -> "false");
    }

    @Test
    void assistantStaysOffUntilConfiguredThenProposesWithResolverVerdict() throws Exception {
        Session admin = login("assistant-admin", ADMIN_PASSWORD);
        createMember();
        Session member = login("assistant-member", MEMBER_PASSWORD);

        // Without an endpoint the assistant answers 503 AI_NOT_CONFIGURED and config is admin-only.
        mockMvc.perform(post("/api/v1/assistant/propose")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("requirements", "需要一个带认证的 Web 服务"))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_NOT_CONFIGURED"));
        mockMvc.perform(put("/api/v1/settings/ai-endpoints/internal-llm")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Internal LLM",
                                "baseUrl", "https://llm.example.com",
                                "apiKey", "k",
                                "model", "m",
                                "promptVersion", "v1"))))
                .andExpect(status().isForbidden());

        // The configured endpoint points at the stub LLM; the API key is never returned.
        mockMvc.perform(put("/api/v1/settings/ai-endpoints/internal-llm")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name",
                                "Internal LLM",
                                "baseUrl",
                                "http://127.0.0.1:" + llmStub.getAddress().getPort(),
                                "apiKey",
                                "sk-stub-secret",
                                "model",
                                "qwen2.5:14b",
                                "promptVersion",
                                "v1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.model").value("qwen2.5:14b"))
                .andExpect(jsonPath("$.data.apiKey").doesNotExist());

        // A member proposes; the suggestion comes back with the dry-run resolver verdict.
        MvcResult proposal = mockMvc.perform(post("/api/v1/assistant/propose")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("requirements", "需要一个带认证的 Web 服务"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.suggestion.familyId").value("spring-boot-web"))
                .andExpect(jsonPath("$.data.verdict.status").value("warning"))
                .andExpect(jsonPath("$.data.metadata.model").value("qwen2.5:14b"))
                .andReturn();
        JsonNode response = objectMapper.readTree(proposal.getResponse().getContentAsString());
        assertThat(response.path("data").path("verdict").path("status").asText())
                .isIn("valid", "warning");

        // The audit carries the prompt hash but never the requirements text.
        MvcResult audit = mockMvc.perform(get("/api/v1/audit")
                        .param("eventType", "assistant.proposal")
                        .cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(1))
                .andReturn();
        String details = objectMapper
                .readTree(audit.getResponse().getContentAsString())
                .path("data")
                .path("items")
                .get(0)
                .path("details")
                .asText();
        assertThat(details).contains("promptHash").doesNotContain("需要认证");

        // Explain: the spec is re-resolved server-side and only prose comes back.
        org.yaml.snakeyaml.Yaml yaml = new org.yaml.snakeyaml.Yaml();
        Map<String, Object> spec = yaml.load(Files.readString(Paths.get(
                System.getProperty("forgex.repo.root", "../.."), "examples/projects/spring-boot-web-sa-token.yaml")));
        @SuppressWarnings("unchecked")
        java.util.List<Map<String, Object>> capabilities =
                (java.util.List<Map<String, Object>>) spec.get("capabilities");
        @SuppressWarnings("unchecked")
        Map<String, Object> provider = (Map<String, Object>) capabilities.get(0).get("provider");
        provider.put("versionRange", "1.0.0");
        mockMvc.perform(post("/api/v1/assistant/explain")
                        .cookie(member.cookie())
                        .header("X-CSRF-Token", member.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("spec", spec))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.explanation").value(EXPLANATION))
                .andExpect(jsonPath("$.data.metadata.planHash").isNotEmpty());
        MvcResult explainAudit = mockMvc.perform(get("/api/v1/audit")
                        .param("eventType", "assistant.explain")
                        .cookie(admin.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.totalItems").value(1))
                .andReturn();
        String explainDetails = objectMapper
                .readTree(explainAudit.getResponse().getContentAsString())
                .path("data")
                .path("items")
                .get(0)
                .path("details")
                .asText();
        assertThat(explainDetails).contains("planHash").doesNotContain("Sa-Token authentication");
    }

    private void createMember() throws Exception {
        Session admin = login("assistant-admin", ADMIN_PASSWORD);
        mockMvc.perform(post("/api/v1/users")
                        .cookie(admin.cookie())
                        .header("X-CSRF-Token", admin.csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", "assistant-member", "password", MEMBER_PASSWORD, "role", "MEMBER"))))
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
            Path root = Files.createTempDirectory("forgex-assistant-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}
