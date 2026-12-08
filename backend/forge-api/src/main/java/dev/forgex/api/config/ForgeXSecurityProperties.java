package dev.forgex.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Server-mode security settings. Local mode does not require authentication. */
@ConfigurationProperties(prefix = "forgex.security")
public class ForgeXSecurityProperties {

    /**
     * Explicit local-experiment escape hatch. When false (default), server mode rejects every
     * endpoint except liveness health until authentication is implemented.
     */
    private boolean allowUnauthenticatedServerMode = false;

    public boolean isAllowUnauthenticatedServerMode() {
        return allowUnauthenticatedServerMode;
    }

    public void setAllowUnauthenticatedServerMode(boolean allowUnauthenticatedServerMode) {
        this.allowUnauthenticatedServerMode = allowUnauthenticatedServerMode;
    }
}
