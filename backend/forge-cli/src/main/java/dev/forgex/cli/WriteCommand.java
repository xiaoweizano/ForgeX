package dev.forgex.cli;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.core.packages.Json;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes a downloaded artifact into a local directory through a running ForgeX local agent
 * (V1.3 CLI-to-agent integration). The agent enforces its workspace boundary, preflight states,
 * explicit conflict decisions and backups; this command is a thin, script-friendly client.
 *
 * <pre>
 *   forge-cli write --agent http://127.0.0.1:47654 --token &lt;token&gt; \
 *       --zip demo-service.zip --dir D:/projects/demo [--decisions pom.xml=overwrite] [--preview] [--json]
 * </pre>
 *
 * Exit codes: 0 written (or preview without conflicts), 1 refused (conflicts need decisions or the
 * agent rejected the request), 2 usage or I/O error.
 */
final class WriteCommand {

    private WriteCommand() {}

    static int run(String[] args, java.io.PrintStream out, java.io.PrintStream err) {
        String agentUrl = null;
        String token = null;
        String directory = null;
        Path zip = null;
        boolean preview = false;
        boolean json = false;
        Map<String, String> decisions = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--agent" -> agentUrl = value(args, ++i, "--agent", err);
                case "--token" -> token = value(args, ++i, "--token", err);
                case "--dir" -> directory = value(args, ++i, "--dir", err);
                case "--zip" -> {
                    String path = value(args, ++i, "--zip", err);
                    zip = path == null ? null : Path.of(path);
                }
                case "--decisions" -> {
                    String decision = value(args, ++i, "--decisions", err);
                    if (decision == null) {
                        return 2;
                    }
                    int separator = decision.indexOf('=');
                    if (separator <= 0) {
                        err.println("--decisions expects path=overwrite|skip, got: " + decision);
                        return 2;
                    }
                    decisions.put(decision.substring(0, separator), decision.substring(separator + 1));
                }
                case "--preview" -> preview = true;
                case "--json" -> json = true;
                case "--help", "-h" -> {
                    usage(out);
                    return 0;
                }
                default -> {
                    err.println("Unknown option: " + args[i]);
                    usage(err);
                    return 2;
                }
            }
        }
        if (agentUrl == null || token == null || directory == null || zip == null) {
            err.println("write requires --agent, --token, --zip and --dir.");
            usage(err);
            return 2;
        }
        return write(agentUrl, token, zip, directory, decisions, preview, json, out, err);
    }

    private static int write(
            String agentUrl,
            String token,
            Path zipFile,
            String directory,
            Map<String, String> decisions,
            boolean previewOnly,
            boolean json,
            java.io.PrintStream out,
            java.io.PrintStream err) {
        if (!Files.isRegularFile(zipFile)) {
            err.println("The artifact ZIP does not exist: " + zipFile);
            return 2;
        }
        String zip;
        try {
            zip = Base64.getEncoder().encodeToString(Files.readAllBytes(zipFile));
        } catch (IOException e) {
            err.println("Could not read the artifact ZIP: " + e.getMessage());
            return 2;
        }
        HttpClient client = HttpClient.newHttpClient();
        try {
            JsonNode preview =
                    post(client, agentUrl, token, "/v1/write/preview", Map.of("directory", directory, "zip", zip));
            List<String> conflicts = new ArrayList<>();
            preview.path("files").forEach(file -> {
                if ("CONFLICT".equals(file.path("state").asText())) {
                    conflicts.add(file.path("path").asText());
                }
            });
            if (previewOnly) {
                if (json) {
                    out.println(Json.toJson(preview));
                } else {
                    printPreview(preview, out);
                }
                return conflicts.isEmpty() || hasAllDecisions(conflicts, decisions) ? 0 : 1;
            }
            List<String> undecided = conflicts.stream()
                    .filter(path -> !decisions.containsKey(path))
                    .toList();
            if (!undecided.isEmpty()) {
                if (json) {
                    out.println(Json.toJson(preview));
                } else {
                    printPreview(preview, out);
                }
                err.println("Conflicting files need a decision (rerun with --decisions <path>=overwrite|skip):");
                undecided.forEach(path -> err.println("  --decisions \"" + path + "\"=overwrite"));
                return 1;
            }
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("directory", directory);
            body.put("zip", zip);
            body.put("decisions", decisions);
            JsonNode outcome = post(client, agentUrl, token, "/v1/write", body);
            if (json) {
                out.println(Json.toJson(outcome));
            } else {
                out.println("Written project into " + outcome.path("directory").asText());
                out.println("  written:   " + names(outcome.path("written")));
                out.println("  unchanged: " + outcome.path("unchanged").size());
                out.println("  skipped:   " + outcome.path("skipped").size());
                out.println("  backed up: " + names(outcome.path("backedUp")));
            }
            return 0;
        } catch (AgentRequestException e) {
            err.println(e.getMessage());
            return 1;
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            err.println("The agent could not be reached: " + e.getMessage());
            return 2;
        }
    }

    private static boolean hasAllDecisions(List<String> conflicts, Map<String, String> decisions) {
        return conflicts.stream().allMatch(decisions::containsKey);
    }

    private static void printPreview(JsonNode preview, java.io.PrintStream out) {
        long fresh = 0;
        long unchanged = 0;
        long conflicts = 0;
        var files = preview.path("files");
        for (JsonNode file : files) {
            switch (file.path("state").asText()) {
                case "NEW" -> fresh++;
                case "UNCHANGED" -> unchanged++;
                case "CONFLICT" -> {
                    conflicts++;
                    out.println("  CONFLICT " + file.path("path").asText());
                }
                default -> {
                    // ignore unknown states
                }
            }
        }
        out.println("Preflight for " + preview.path("directory").asText() + ": " + files.size() + " files, " + fresh
                + " new, " + unchanged + " unchanged, " + conflicts + " conflict(s)");
    }

    private static String names(JsonNode array) {
        List<String> names = new ArrayList<>();
        array.forEach(item -> names.add(item.asText()));
        return names.isEmpty() ? "(none)" : String.join(", ", names);
    }

    private static JsonNode post(HttpClient client, String agentUrl, String token, String path, Map<String, ?> body)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(agentUrl.replaceAll("/$", "") + path))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + token)
                .POST(HttpRequest.BodyPublishers.ofString(Json.toJson(body)))
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        JsonNode payload;
        try {
            payload = Json.mapper().readTree(response.body());
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            payload = Json.mapper().createObjectNode();
        }
        if (response.statusCode() >= 400) {
            throw new AgentRequestException("The agent rejected the request (" + response.statusCode() + "): "
                    + payload.path("code").asText("AGENT_ERROR") + " — "
                    + payload.path("message").asText(""));
        }
        return payload;
    }

    private static String value(String[] args, int index, String option, java.io.PrintStream err) {
        if (index >= args.length) {
            err.println("Missing value for " + option);
            return null;
        }
        return args[index];
    }

    private static void usage(java.io.PrintStream stream) {
        stream.println("""
                ForgeX CLI — write a generated artifact into a folder through the local agent (V1.3)

                Usage:
                  forge-cli write --agent <url> --token <token> --zip <artifact.zip> --dir <absolute-dir>
                                  [--decisions <path>=overwrite|skip]... [--preview] [--json]

                The agent (forge-agent) enforces its approved workspaces, preflight states, explicit
                conflict decisions and backups. --preview reports the preflight and writes nothing.
                Exit codes: 0 written, 1 refused/conflicts, 2 usage or I/O error.
                """);
    }

    /** Agent returned an error response (mapped to exit code 1). */
    private static final class AgentRequestException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        AgentRequestException(String message) {
            super(message);
        }
    }
}
