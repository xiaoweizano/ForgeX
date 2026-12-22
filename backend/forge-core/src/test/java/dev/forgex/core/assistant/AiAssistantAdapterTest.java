package dev.forgex.core.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.Json;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** V3.1 assistant adapter: OpenAI-compatible call, strict suggestion parsing, error surfacing. */
class AiAssistantAdapterTest {

    private HttpServer server;
    private AiAssistantAdapter adapter;
    private AiEndpoint endpoint;
    private final AtomicReference<String> lastAuth = new AtomicReference<>();
    private final AtomicReference<String> lastBody = new AtomicReference<>();

    private static final String GOOD_SUGGESTION =
            "{\"familyId\":\"spring-boot-web\",\"capabilities\":[{\"capabilityId\":\"authentication\","
                    + "\"providerId\":\"org.forgex.auth.sa-token\",\"versionRange\":\"1.0.0\","
                    + "\"reason\":\"fits requirements\"}],\"notes\":\"ok\"}";

    @BeforeEach
    void setUp() throws IOException {
        adapter = new AiAssistantAdapter();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        endpoint = new AiEndpoint(
                "corp",
                "Corp LLM",
                "http://127.0.0.1:" + server.getAddress().getPort(),
                "sk-secret",
                "qwen2.5:14b",
                "v1");
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void callsChatCompletionsAndParsesTheSuggestion() {
        server.createContext("/v1/chat/completions", exchange -> {
            lastAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, 200, "{\"choices\":[{\"message\":{\"content\":" + Json.toJson(GOOD_SUGGESTION) + "}}]}");
            exchange.close();
        });

        AiSuggestion suggestion = adapter.propose(endpoint, "FAMILIES:\nspring-boot-web", "需要认证");

        assertThat(suggestion.familyId()).isEqualTo("spring-boot-web");
        assertThat(suggestion.capabilities()).hasSize(1);
        assertThat(suggestion.capabilities().get(0).providerId()).isEqualTo("org.forgex.auth.sa-token");
        assertThat(lastAuth.get()).isEqualTo("Bearer sk-secret");
        // The requirements text travels inside the prompt.
        assertThat(lastBody.get()).contains("需要认证").contains("FAMILIES");
    }

    @Test
    void markdownFencesAndMissingContentAreMalformed() {
        server.createContext("/v1/chat/completions", exchange -> {
            respond(exchange, 200, "{\"choices\":[{\"message\":{\"content\":\"```json\\n{}\\n```\"}}]}");
            exchange.close();
        });
        assertThatThrownBy(() -> adapter.propose(endpoint, "c", "r"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("markdown");

        assertThatThrownBy(() -> adapter.extractContent("{\"choices\":[]}"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("no message content");
    }

    @Test
    void endpointErrorsSurfaceAsUnavailable() {
        server.createContext("/v1/chat/completions", exchange -> {
            respond(exchange, 401, "{\"error\":{\"message\":\"bad key\"}}");
            exchange.close();
        });
        assertThatThrownBy(() -> adapter.propose(endpoint, "c", "r"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("HTTP 401");
    }

    @Test
    void suggestionParsingRejectsBadDocuments() {
        assertThatThrownBy(() -> adapter.parseSuggestion("{\"familyId\":\"Bad\",\"capabilities\":[]}"))
                .hasMessageContaining("familyId");
        assertThatThrownBy(() -> adapter.parseSuggestion(
                        "{\"familyId\":\"go-http-service\",\"capabilities\":[{\"capabilityId\":\"web\","
                                + "\"providerId\":\"not an id\",\"versionRange\":\"1.0.0\",\"reason\":\"r\"}]}"))
                .hasMessageContaining("providerId");

        // An empty capability list is valid (the family alone may satisfy the design).
        var valid = adapter.parseSuggestion("{\"familyId\":\"go-http-service\",\"capabilities\":[],\"notes\":\"n\"}");
        assertThat(valid.capabilities()).isEmpty();
        assertThat(valid.notes()).isEqualTo("n");
        // More than 10 picks are rejected.
        StringBuilder many = new StringBuilder("{\"familyId\":\"go-http-service\",\"capabilities\":[");
        for (int i = 0; i < 11; i++) {
            many.append(i > 0 ? "," : "")
                    .append(
                            "{\"capabilityId\":\"web\",\"providerId\":null,\"versionRange\":\"1.0.0\",\"reason\":\"r\"}");
        }
        many.append("],\"notes\":\"\"}");
        assertThatThrownBy(() -> adapter.parseSuggestion(many.toString())).hasMessageContaining("at most 10");
    }

    @Test
    void promptHardLimitsAndDelimitsTheRequirementsText() {
        String prompt = AiAssistantAdapter.buildPrompt("catalog", "x".repeat(5000));
        assertThat(prompt).contains("<<<REQUIREMENTS");
        assertThat(prompt.length()).isLessThan(6000);
    }

    @Test
    void explainReturnsTheProseContent() {
        server.createContext("/v1/chat/completions", exchange -> {
            respond(exchange, 200, "{\"choices\":[{\"message\":{\"content\":\"This project uses...\"}}]}");
            exchange.close();
        });
        AiEndpoint explainEndpoint = new AiEndpoint(
                "corp",
                "Corp LLM",
                "http://127.0.0.1:" + server.getAddress().getPort(),
                "sk-secret",
                "qwen2.5:14b",
                "v1");

        String explanation = adapter.explain(explainEndpoint, "STATUS: valid");

        assertThat(explanation).isEqualTo("This project uses...");
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
