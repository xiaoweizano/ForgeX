package dev.forgex.core.packages;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * HTTP client for a configured private package registry (V2.2, ADR-043): a remote ForgeX server.
 * Authenticates with the configured account via the remote's normal session login, then reads the
 * registry listing and package archives. HTTPS is required (loopback http allowed); redirects are
 * never followed; response sizes are capped.
 */
public class RegistryClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);
    private static final long MAX_LISTING_BYTES = 2_000_000;
    private static final String SESSION_COOKIE = "FORGEX_SESSION";

    private final HttpClient client;
    private final long maxArchiveBytes;

    public RegistryClient(long maxArchiveBytes) {
        this.maxArchiveBytes = maxArchiveBytes;
        this.client = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    /** One package advertised by a registry: an enabled, shared version on the remote server. */
    public record RegistryPackage(
            String type,
            String packageId,
            String version,
            String name,
            String license,
            String archiveSha256,
            long archiveSizeBytes) {}

    /** Lists the packages the registry offers (enabled shared versions of the remote catalog). */
    public List<RegistryPackage> listPackages(PrivateRegistry registry) {
        String session = login(registry);
        JsonNode data = getJson(registry, session, registry.baseUrl() + "/api/v1/registry/packages", MAX_LISTING_BYTES);
        // The registry endpoint returns the listing directly as data (an array).
        JsonNode items = data.isArray() ? data : data.path("items");
        List<RegistryPackage> packages = new ArrayList<>();
        if (items.isArray()) {
            for (JsonNode item : items) {
                packages.add(new RegistryPackage(
                        item.path("type").asText(),
                        item.path("packageId").asText(),
                        item.path("version").asText(),
                        item.path("name").asText(),
                        item.path("license").asText(null),
                        item.path("archiveSha256").asText(null),
                        item.path("archiveSizeBytes").asLong()));
            }
        }
        return List.copyOf(packages);
    }

    /** Downloads one package archive from the registry; the size is capped before parsing. */
    public byte[] fetchArchive(PrivateRegistry registry, PackageType type, String packageId, String version) {
        String session = login(registry);
        String url = registry.baseUrl() + "/api/v1/registry/" + type.apiName() + "s/" + packageId + "/versions/"
                + version + "/archive";
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Cookie", SESSION_COOKIE + "=" + session)
                .GET()
                .build();
        HttpResponse<InputStream> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException | InterruptedException e) {
            throw unavailable("The registry could not be reached.", e);
        }
        try (InputStream body = response.body()) {
            if (response.statusCode() != 200) {
                throw unavailable("The registry responded with HTTP " + response.statusCode() + ".", null);
            }
            byte[] archive = body.readNBytes((int) Math.min(Long.MAX_VALUE, maxArchiveBytes + 1));
            if (archive.length > maxArchiveBytes) {
                throw new ForgeXException(
                        ApiErrorCode.PAYLOAD_TOO_LARGE,
                        "The registry archive exceeds the configured package size limit.");
            }
            return archive;
        } catch (IOException e) {
            throw unavailable("The registry archive could not be read.", e);
        }
    }

    /** Logs in on the remote server and returns the session cookie value for subsequent reads. */
    private String login(PrivateRegistry registry) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(registry.baseUrl() + "/api/v1/auth/login"))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        Json.toJson(Map.of("username", registry.username(), "password", registry.password()))))
                .build();
        HttpResponse<java.util.stream.Stream<String>> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofLines());
        } catch (IOException | InterruptedException e) {
            throw unavailable("The registry could not be reached.", e);
        }
        try (java.util.stream.Stream<String> lines = response.body()) {
            String body = lines.reduce("", (a, b) -> a + b);
            if (response.statusCode() != 200) {
                throw unavailable(
                        "The registry rejected the configured account (HTTP " + response.statusCode() + ").", null);
            }
            JsonNode data = Json.parseJson(body).path("data");
            if (data.isMissingNode() || data.path("username").asText().isEmpty()) {
                throw unavailable("The registry login response was not understood.", null);
            }
        }
        Optional<String> cookie = response.headers().allValues("set-cookie").stream()
                .filter(value -> value.startsWith(SESSION_COOKIE + "="))
                .findFirst();
        if (cookie.isEmpty()) {
            throw unavailable("The registry did not issue a session.", null);
        }
        return cookie.get().substring(SESSION_COOKIE.length() + 1).split(";", 2)[0];
    }

    private JsonNode getJson(PrivateRegistry registry, String session, String url, long maxBytes) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/json")
                .header("Cookie", SESSION_COOKIE + "=" + session)
                .GET()
                .build();
        HttpResponse<byte[]> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException | InterruptedException e) {
            throw unavailable("The registry could not be reached.", e);
        }
        if (response.statusCode() != 200) {
            throw unavailable("The registry responded with HTTP " + response.statusCode() + ".", null);
        }
        if (response.body().length > maxBytes) {
            throw new ForgeXException(
                    ApiErrorCode.PAYLOAD_TOO_LARGE, "The registry listing exceeds the response size limit.");
        }
        String text = new String(response.body(), java.nio.charset.StandardCharsets.UTF_8);
        JsonNode envelope = Json.parseJson(text);
        return envelope.path("data").isMissingNode() ? envelope : envelope.path("data");
    }

    private static ForgeXException unavailable(String message, Exception cause) {
        return new ForgeXException(ApiErrorCode.REGISTRY_UNAVAILABLE, message, cause);
    }
}
