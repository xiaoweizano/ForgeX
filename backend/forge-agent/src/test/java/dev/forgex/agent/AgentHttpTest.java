package dev.forgex.agent;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import dev.forgex.core.packages.DeterministicZip;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

/** End-to-end HTTP surface: loopback server, bearer auth, workspace gate, preflight and write. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AgentHttpTest {

    private static final String TOKEN = "http-test-token";
    private static final byte[] ZIP =
            DeterministicZip.build(Map.of("pom.xml", "<project/>".getBytes(StandardCharsets.UTF_8)));

    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @TempDir
    static Path tempDir;

    private HttpServer server;
    private String baseUrl;

    @BeforeAll
    void startServer() throws Exception {
        Path workspace = Files.createDirectories(tempDir.resolve("workspace"));
        AgentCore core = new AgentCore(List.of(workspace.toString()), TOKEN, Clock.systemUTC());
        server = AgentMain.createServer(core, 0);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterAll
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void rejectsRequestsWithoutTheBearerToken() throws Exception {
        HttpResponse<String> response = post("/v1/info", Map.of(), null);
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(objectMapper.readTree(response.body()).path("code").asText()).isEqualTo("UNAUTHORIZED");

        HttpResponse<String> wrong = post("/v1/info", Map.of(), "wrong-token");
        assertThat(wrong.statusCode()).isEqualTo(401);
    }

    @Test
    void servesInfoWithTheApprovedWorkspaces() throws Exception {
        HttpResponse<String> response = post("/v1/info", Map.of(), TOKEN);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode info = objectMapper.readTree(response.body());
        assertThat(info.path("agent").asText()).isEqualTo("forge-agent");
        assertThat(info.path("workspaces")).hasSize(1);
    }

    @Test
    void preflightsAndWritesInsideTheWorkspaceAndRejectsOutside() throws Exception {
        Path inside = Files.createDirectories(tempDir.resolve("workspace/project"));
        Map<String, Object> body = Map.of(
                "directory", inside.toString(),
                "zip", Base64.getEncoder().encodeToString(ZIP));

        HttpResponse<String> preview = post("/v1/write/preview", body, TOKEN);
        assertThat(preview.statusCode()).isEqualTo(200);
        JsonNode previewBody = objectMapper.readTree(preview.body());
        assertThat(previewBody.path("files").get(0).path("state").asText()).isEqualTo("NEW");
        assertThat(Files.exists(inside.resolve("pom.xml"))).isFalse();

        HttpResponse<String> write = post("/v1/write", body, TOKEN);
        assertThat(write.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(write.body()).path("written").get(0).asText())
                .isEqualTo("pom.xml");
        assertThat(Files.exists(inside.resolve("pom.xml"))).isTrue();

        Path outside = Files.createDirectories(tempDir.resolve("outside"));
        HttpResponse<String> denied =
                post("/v1/write/preview", Map.of("directory", outside.toString(), "zip", body.get("zip")), TOKEN);
        assertThat(denied.statusCode()).isEqualTo(403);
        assertThat(objectMapper.readTree(denied.body()).path("code").asText()).isEqualTo("FORBIDDEN");
    }

    @Test
    void answersCorsPreflight() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/v1/write"))
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).contains("*");
    }

    private HttpResponse<String> post(String path, Map<String, Object> body, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
