package dev.forgex.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.Json;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * The ForgeX local agent (V1.3): a loopback-only HTTP process that writes generated projects into
 * user-approved workspaces. Started with {@code --allow <dir>} per approved workspace; prints the
 * bearer token on startup (or accepts {@code --token} / {@code FORGEX_AGENT_TOKEN}). Every decision
 * — workspace boundary, preflight, explicit conflict decisions, backups — is enforced by
 * {@link AgentCore}, the same rules the platform's local mode uses.
 */
public final class AgentMain {

    private static final int MAX_BODY_BYTES = 32 * 1024 * 1024;

    private AgentMain() {}

    public static void main(String[] args) throws Exception {
        int port = 0;
        String token = System.getenv("FORGEX_AGENT_TOKEN");
        List<String> workspaces = new ArrayList<>();
        List<String> openCommand = List.of();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--port" -> port = Integer.parseInt(value(args, ++i, "--port"));
                case "--allow" -> workspaces.add(value(args, ++i, "--allow"));
                case "--token" -> token = value(args, ++i, "--token");
                case "--open-cmd" ->
                    openCommand = List.of(value(args, ++i, "--open-cmd").strip().split("\\s+"));
                case "--help", "-h" -> {
                    System.out.println("""
                            ForgeX local agent — writes generated projects into approved workspaces (V1.3)

                            Usage:
                              forge-agent --allow <directory> [--allow <directory>...] [--port <port>]
                                          [--token <token>] [--open-cmd "<command>"]

                            The agent binds to 127.0.0.1 only and requires the bearer token for every request.
                            Without --token / FORGEX_AGENT_TOKEN a random token is generated and printed.
                            --open-cmd selects the IDE used by POST /v1/open (default: the file manager).
                            """);
                    return;
                }
                default -> {
                    System.err.println("Unknown option: " + args[i]);
                    System.exit(2);
                }
            }
        }
        if (token == null || token.isBlank()) {
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            token = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        }
        List<String> resolvedOpenCommand = openCommand;
        AgentCore core = new AgentCore(workspaces, token, Clock.systemUTC(), command -> {
            try {
                new ProcessBuilder(command).start();
            } catch (IOException e) {
                System.err.println("Could not open the path (" + command.get(0) + "): " + e.getMessage());
            }
        });

        HttpServer server = createServer(core, port, resolvedOpenCommand);
        server.start();

        System.out.println("ForgeX local agent listening on http://127.0.0.1:"
                + server.getAddress().getPort());
        System.out.println("workspaces: " + (core.workspaces().isEmpty() ? "(none approved)" : core.workspaces()));
        System.out.println("token: " + token);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(0)));
        Thread.currentThread().join();
    }

    /** Builds the loopback HTTP server for the given core (also used by the HTTP tests). */
    public static HttpServer createServer(AgentCore core, int port) throws IOException {
        return createServer(core, port, List.of());
    }

    public static HttpServer createServer(AgentCore core, int port, List<String> openCommand) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        server.createContext("/v1/info", exchange -> handle(exchange, core, AgentMain::info));
        server.createContext("/v1/write/preview", exchange -> handle(exchange, core, AgentMain::writePreview));
        server.createContext("/v1/write", exchange -> handle(exchange, core, AgentMain::write));
        server.createContext(
                "/v1/open",
                exchange -> handle(exchange, core, (agent, body) -> agent.open(required(body, "path"), openCommand)));
        server.setExecutor(Executors.newFixedThreadPool(4));
        return server;
    }

    private interface Action {
        Object run(AgentCore core, JsonNode body) throws IOException;
    }

    private static Object info(AgentCore core, JsonNode body) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("agent", "forge-agent");
        info.put("version", "2.10.0");
        info.put("workspaces", core.workspaces());
        return info;
    }

    private static Object writePreview(AgentCore core, JsonNode body) {
        return core.preview(required(body, "directory"), zip(body));
    }

    private static Object write(AgentCore core, JsonNode body) {
        Map<String, String> decisions = new LinkedHashMap<>();
        body.path("decisions")
                .fields()
                .forEachRemaining(
                        entry -> decisions.put(entry.getKey(), entry.getValue().asText()));
        return core.write(
                required(body, "directory"),
                zip(body),
                decisions,
                body.path("requestId").asText(null));
    }

    private static String required(JsonNode body, String field) {
        String value = body.path(field).asText(null);
        if (value == null || value.isBlank()) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "The '" + field + "' field is required.");
        }
        return value;
    }

    private static byte[] zip(JsonNode body) {
        String encoded = required(body, "zip");
        try {
            return Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException e) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "The 'zip' field must be Base64-encoded.");
        }
    }

    private static void handle(HttpExchange exchange, AgentCore core, Action action) throws IOException {
        try {
            addCors(exchange);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!core.authorized(exchange.getRequestHeaders().getFirst("Authorization"))) {
                respond(
                        exchange,
                        ApiErrorCode.UNAUTHORIZED.httpStatus(),
                        Map.of(
                                "code",
                                ApiErrorCode.UNAUTHORIZED.code(),
                                "message",
                                "A valid agent bearer token is required."));
                return;
            }
            JsonNode body = Json.mapper().createObjectNode();
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                byte[] raw = readBody(exchange);
                if (raw.length > 0) {
                    body = Json.mapper().readTree(raw);
                }
            }
            Object result = action.run(core, body);
            respond(exchange, 200, Json.mapper().valueToTree(result));
        } catch (ForgeXException e) {
            respond(exchange, e.code().httpStatus(), Map.of("code", e.code().code(), "message", e.getMessage()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            respond(
                    exchange,
                    ApiErrorCode.VALIDATION_FAILED.httpStatus(),
                    Map.of(
                            "code",
                            ApiErrorCode.VALIDATION_FAILED.code(),
                            "message",
                            "The request body is not valid JSON."));
        } catch (RuntimeException e) {
            respond(
                    exchange,
                    ApiErrorCode.INTERNAL_ERROR.httpStatus(),
                    Map.of(
                            "code",
                            ApiErrorCode.INTERNAL_ERROR.code(),
                            "message",
                            "The agent failed to process the request."));
        } finally {
            exchange.close();
        }
    }

    private static byte[] readBody(HttpExchange exchange) throws IOException {
        byte[] raw = exchange.getRequestBody().readNBytes(MAX_BODY_BYTES + 1);
        if (raw.length > MAX_BODY_BYTES) {
            throw new ForgeXException(ApiErrorCode.PAYLOAD_TOO_LARGE, "The request body exceeds the agent limit.");
        }
        return raw;
    }

    private static void addCors(HttpExchange exchange) {
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Authorization, Content-Type");
    }

    private static void respond(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] bytes = (body instanceof JsonNode node ? node : new ObjectMapper().valueToTree(body))
                .toString()
                .getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static String value(String[] args, int index, String option) {
        if (index >= args.length) {
            System.err.println("Missing value for " + option);
            System.exit(2);
        }
        return args[index];
    }
}
