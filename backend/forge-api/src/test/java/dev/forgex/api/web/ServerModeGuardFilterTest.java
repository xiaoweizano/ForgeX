package dev.forgex.api.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.api.config.ForgeXSecurityProperties;
import dev.forgex.core.platform.BuildVerificationIsolation;
import dev.forgex.core.platform.PlatformMetadata;
import dev.forgex.core.platform.RuntimeMode;
import jakarta.servlet.FilterChain;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ServerModeGuardFilterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void blocksServerModeRequestsExceptHealth() throws Exception {
        ServerModeGuardFilter filter = filter(RuntimeMode.SERVER, false);

        MockHttpServletResponse blocked = invoke(filter, "GET", "/api/v1/system/info");
        assertThat(blocked.getStatus()).isEqualTo(503);
        JsonNode body = objectMapper.readTree(blocked.getContentAsString());
        assertThat(body.get("code").asText()).isEqualTo("SERVER_MODE_NOT_READY");
        assertThat(body.get("traceId").asText()).isEqualTo("no-trace");

        MockHttpServletResponse health = invoke(filter, "GET", "/api/v1/system/health");
        assertThat(health.getStatus()).isEqualTo(200);
    }

    @Test
    void blocksOpenApiAndSwaggerInServerMode() throws Exception {
        ServerModeGuardFilter filter = filter(RuntimeMode.SERVER, false);

        assertThat(invoke(filter, "GET", "/v3/api-docs").getStatus()).isEqualTo(503);
        assertThat(invoke(filter, "GET", "/swagger-ui/index.html").getStatus()).isEqualTo(503);
    }

    @Test
    void allowsLocalModeExplicitOptOutAndPreflight() throws Exception {
        assertThat(invoke(filter(RuntimeMode.LOCAL, false), "GET", "/api/v1/system/info")
                        .getStatus())
                .isEqualTo(200);
        assertThat(invoke(filter(RuntimeMode.SERVER, true), "GET", "/api/v1/system/info")
                        .getStatus())
                .isEqualTo(200);
        assertThat(invoke(filter(RuntimeMode.SERVER, false), "OPTIONS", "/api/v1/system/info")
                        .getStatus())
                .isEqualTo(200);
    }

    private ServerModeGuardFilter filter(RuntimeMode mode, boolean allowUnauthenticated) {
        ForgeXSecurityProperties properties = new ForgeXSecurityProperties();
        properties.setAllowUnauthenticatedServerMode(allowUnauthenticated);
        PlatformMetadata metadata = new PlatformMetadata(
                "0.1.0-SNAPSHOT",
                mode,
                Instant.parse("2026-12-05T00:00:00Z"),
                "1",
                "2026.12.1",
                "0.1.0-SNAPSHOT",
                false,
                BuildVerificationIsolation.DISABLED);
        return new ServerModeGuardFilter(
                metadata, properties, new dev.forgex.api.security.ServerAuthState(), objectMapper);
    }

    private MockHttpServletResponse invoke(ServerModeGuardFilter filter, String method, String path) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainInvoked = new AtomicBoolean(false);
        FilterChain chain = (requestArg, responseArg) -> chainInvoked.set(true);
        filter.doFilter(request, response, chain);
        if (chainInvoked.get() && response.getStatus() == 0) {
            response.setStatus(200);
        }
        return response;
    }
}
