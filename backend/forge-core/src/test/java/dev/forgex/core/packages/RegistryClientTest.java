package dev.forgex.core.packages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import dev.forgex.common.error.ForgeXException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** V2.2 registry client: session login, listing, archive fetch and response size caps. */
class RegistryClientTest {

    private HttpServer server;
    private RegistryClient client;
    private PrivateRegistry registry;
    private final AtomicReference<String> lastCookie = new AtomicReference<>();

    @BeforeEach
    void setUp() throws IOException {
        client = new RegistryClient(64);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        registry = new PrivateRegistry(
                "corp", "Corp", "http://127.0.0.1:" + server.getAddress().getPort(), "reader", "pw");
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void logsInListsAndFetchesArchives() {
        server.createContext("/api/v1/auth/login", exchange -> {
            exchange.getResponseHeaders().add("Set-Cookie", "FORGEX_SESSION=s3cr3t; Path=/; HttpOnly");
            send(exchange, 200, "{\"data\":{\"username\":\"reader\",\"role\":\"MEMBER\",\"csrfToken\":\"c\"}}");
            exchange.close();
        });
        server.createContext("/api/v1/registry/packages", exchange -> {
            lastCookie.set(exchange.getRequestHeaders().getFirst("Cookie"));
            send(
                    exchange,
                    200,
                    "{\"data\":{\"items\":[{"
                            + "\"type\":\"provider\",\"packageId\":\"org.example.auth\",\"version\":\"1.0.0\","
                            + "\"name\":\"Example Auth\",\"license\":\"Apache-2.0\","
                            + "\"archiveSha256\":\"abc123\",\"archiveSizeBytes\":10}]}}");
            exchange.close();
        });
        byte[] archiveBytes = "zip-bytes".getBytes(StandardCharsets.UTF_8);
        server.createContext("/api/v1/registry/providers/org.example.auth/versions/1.0.0/archive", exchange -> {
            exchange.sendResponseHeaders(200, archiveBytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(archiveBytes);
            }
            exchange.close();
        });

        List<RegistryClient.RegistryPackage> packages = client.listPackages(registry);

        assertThat(packages).hasSize(1);
        assertThat(packages.get(0).packageId()).isEqualTo("org.example.auth");
        assertThat(packages.get(0).archiveSha256()).isEqualTo("abc123");
        assertThat(lastCookie.get()).isEqualTo("FORGEX_SESSION=s3cr3t");
        assertThat(client.fetchArchive(registry, PackageType.PROVIDER, "org.example.auth", "1.0.0"))
                .isEqualTo(archiveBytes);
    }

    @Test
    void capsOversizedArchivesAndSurfacesLoginFailures() {
        server.createContext("/api/v1/auth/login", exchange -> {
            exchange.getResponseHeaders().add("Set-Cookie", "FORGEX_SESSION=s; Path=/");
            send(exchange, 200, "{\"data\":{\"username\":\"reader\"}}");
            exchange.close();
        });
        byte[] tooBig = new byte[65];
        server.createContext("/api/v1/registry/providers/org.example/versions/1.0.0/archive", exchange -> {
            exchange.sendResponseHeaders(200, tooBig.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(tooBig);
            }
            exchange.close();
        });
        server.createContext("/api/v1/registry/packages", exchange -> {
            send(exchange, 500, "{\"error\":{}}");
            exchange.close();
        });

        assertThatThrownBy(() -> client.fetchArchive(registry, PackageType.PROVIDER, "org.example", "1.0.0"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("size limit");
        assertThatThrownBy(() -> client.listPackages(registry))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("HTTP 500");
    }

    @Test
    void rejectedCredentialsSurfaceAsRegistryUnavailable() {
        server.createContext("/api/v1/auth/login", exchange -> {
            send(exchange, 401, "{\"error\":{\"code\":\"UNAUTHORIZED\"}}");
            exchange.close();
        });

        assertThatThrownBy(() -> client.listPackages(registry))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("rejected the configured account");
    }

    private static void send(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
