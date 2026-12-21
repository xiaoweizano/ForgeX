package dev.forgex.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Server-mode security settings (ADR-017). Local mode does not require authentication.
 *
 * <p>Authentication turns on when an admin password hash and/or API token hash is configured.
 * Generate hashes offline with {@code forge-cli hash-password <secret>}. Until then server mode
 * keeps failing closed with {@code SERVER_MODE_NOT_READY}.
 */
@ConfigurationProperties(prefix = "forgex.security")
public class ForgeXSecurityProperties {

    /**
     * Explicit local-experiment escape hatch. When false (default), server mode rejects every
     * endpoint except liveness health until authentication is configured.
     */
    private boolean allowUnauthenticatedServerMode = false;

    /** Administrator username for the UI session login (single administrator in V2.0). */
    private String adminUsername = "admin";

    /** PBKDF2 hash of the administrator password ({@code forge-cli hash-password}). */
    private String adminPasswordHash;

    /** Optional PBKDF2 hash of a static bearer token for API clients. */
    private String apiTokenHash;

    /** Session lifetime in hours; expired sessions fail closed. */
    private int sessionTtlHours = 12;

    /** Mark the session cookie Secure (keep true behind TLS; tests/local HTTP set false). */
    private boolean secureCookies = true;

    /** Login attempt cap per client per minute. */
    private int loginAttemptsPerMinute = 10;

    /** OIDC client secret (V2.1); comes from configuration/environment, never the settings table. */
    private String oidcClientSecret;

    /** True when at least one credential is configured; server mode then authenticates instead. */
    public boolean authenticationConfigured() {
        return (adminPasswordHash != null && !adminPasswordHash.isBlank())
                || (apiTokenHash != null && !apiTokenHash.isBlank());
    }

    public boolean isAllowUnauthenticatedServerMode() {
        return allowUnauthenticatedServerMode;
    }

    public void setAllowUnauthenticatedServerMode(boolean allowUnauthenticatedServerMode) {
        this.allowUnauthenticatedServerMode = allowUnauthenticatedServerMode;
    }

    public String getAdminUsername() {
        return adminUsername;
    }

    public void setAdminUsername(String adminUsername) {
        this.adminUsername = adminUsername;
    }

    public String getAdminPasswordHash() {
        return adminPasswordHash;
    }

    public void setAdminPasswordHash(String adminPasswordHash) {
        this.adminPasswordHash = adminPasswordHash;
    }

    public String getApiTokenHash() {
        return apiTokenHash;
    }

    public void setApiTokenHash(String apiTokenHash) {
        this.apiTokenHash = apiTokenHash;
    }

    public int getSessionTtlHours() {
        return sessionTtlHours;
    }

    public void setSessionTtlHours(int sessionTtlHours) {
        this.sessionTtlHours = sessionTtlHours;
    }

    public boolean isSecureCookies() {
        return secureCookies;
    }

    public void setSecureCookies(boolean secureCookies) {
        this.secureCookies = secureCookies;
    }

    public int getLoginAttemptsPerMinute() {
        return loginAttemptsPerMinute;
    }

    public void setLoginAttemptsPerMinute(int loginAttemptsPerMinute) {
        this.loginAttemptsPerMinute = loginAttemptsPerMinute;
    }

    public String getOidcClientSecret() {
        return oidcClientSecret;
    }

    public void setOidcClientSecret(String oidcClientSecret) {
        this.oidcClientSecret = oidcClientSecret;
    }
}
