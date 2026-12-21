package dev.forgex.api.security.oidc;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * OIDC single sign-on settings (V2.1), stored as {@code sso.oidc.*} platform settings. The client
 * secret is NOT stored here: it comes from the {@code forgex.security.oidc-client-secret}
 * configuration property (environment variable) so secrets never live in the settings table.
 */
public record OidcSettings(
        boolean enabled,
        String issuer,
        String clientId,
        String authorizationEndpoint,
        String tokenEndpoint,
        String jwksUri,
        String usernameClaim,
        String defaultRole,
        boolean autoProvision,
        String redirectUri) {

    public static final String ENABLED_KEY = "sso.oidc.enabled";
    public static final String ISSUER_KEY = "sso.oidc.issuer";
    public static final String CLIENT_ID_KEY = "sso.oidc.client-id";
    public static final String AUTHORIZATION_ENDPOINT_KEY = "sso.oidc.authorization-endpoint";
    public static final String TOKEN_ENDPOINT_KEY = "sso.oidc.token-endpoint";
    public static final String JWKS_URI_KEY = "sso.oidc.jwks-uri";
    public static final String USERNAME_CLAIM_KEY = "sso.oidc.username-claim";
    public static final String DEFAULT_ROLE_KEY = "sso.oidc.default-role";
    public static final String AUTO_PROVISION_KEY = "sso.oidc.auto-provision";
    public static final String REDIRECT_URI_KEY = "sso.oidc.redirect-uri";

    private static final Set<String> ROLES = Set.of("ADMIN", "MEMBER");
    private static final Pattern CLAIM_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_.]{0,63}$");

    public OidcSettings {
        usernameClaim = usernameClaim == null || usernameClaim.isBlank() ? "preferred_username" : usernameClaim;
        defaultRole = defaultRole == null || defaultRole.isBlank() ? "MEMBER" : defaultRole;
    }

    /** Default: disabled. */
    public static OidcSettings disabled() {
        return new OidcSettings(false, "", "", "", "", "", "preferred_username", "MEMBER", true, "");
    }

    public static OidcSettings parse(Map<String, String> settings) {
        if (settings == null) {
            return disabled();
        }
        return new OidcSettings(
                "true".equalsIgnoreCase(value(settings, ENABLED_KEY)),
                value(settings, ISSUER_KEY),
                value(settings, CLIENT_ID_KEY),
                value(settings, AUTHORIZATION_ENDPOINT_KEY),
                value(settings, TOKEN_ENDPOINT_KEY),
                value(settings, JWKS_URI_KEY),
                value(settings, USERNAME_CLAIM_KEY),
                value(settings, DEFAULT_ROLE_KEY).toUpperCase(Locale.ROOT),
                !"false".equalsIgnoreCase(value(settings, AUTO_PROVISION_KEY)),
                value(settings, REDIRECT_URI_KEY));
    }

    private static String value(Map<String, String> settings, String key) {
        String value = settings.get(key);
        return value == null ? "" : value.strip();
    }

    /** Validates the settings on write; returns the normalized copy. */
    public static OidcSettings validate(OidcSettings input) {
        if (input == null) {
            throw invalid("An OIDC configuration object is required.");
        }
        OidcSettings normalized = new OidcSettings(
                input.enabled(),
                strip(input.issuer()),
                strip(input.clientId()),
                strip(input.authorizationEndpoint()),
                strip(input.tokenEndpoint()),
                strip(input.jwksUri()),
                input.usernameClaim() == null || input.usernameClaim().isBlank()
                        ? "preferred_username"
                        : input.usernameClaim().strip(),
                input.defaultRole() == null || input.defaultRole().isBlank()
                        ? "MEMBER"
                        : input.defaultRole().strip().toUpperCase(Locale.ROOT),
                input.autoProvision(),
                strip(input.redirectUri()));
        if (!CLAIM_PATTERN.matcher(normalized.usernameClaim()).matches()) {
            throw invalid("usernameClaim must match " + CLAIM_PATTERN.pattern() + ".");
        }
        if (!ROLES.contains(normalized.defaultRole())) {
            throw invalid("defaultRole must be ADMIN or MEMBER.");
        }
        if (!normalized.enabled()) {
            return normalized;
        }
        if (normalized.issuer().isBlank()) {
            throw invalid("issuer is required when OIDC is enabled.");
        }
        if (!validUrl(normalized.issuer())) {
            throw invalid("issuer must be an http(s) URL without credentials, query or fragment.");
        }
        if (normalized.clientId().isBlank() || normalized.clientId().length() > 200) {
            throw invalid("clientId is required when OIDC is enabled.");
        }
        if (!validUrl(normalized.authorizationEndpoint())) {
            throw invalid("authorizationEndpoint must be an http(s) URL without credentials, query or fragment.");
        }
        if (!validUrl(normalized.tokenEndpoint())) {
            throw invalid("tokenEndpoint must be an http(s) URL without credentials, query or fragment.");
        }
        if (!validUrl(normalized.jwksUri())) {
            throw invalid("jwksUri must be an http(s) URL without credentials, query or fragment.");
        }
        if (!normalized.redirectUri().isBlank() && !validUrl(normalized.redirectUri())) {
            throw invalid("redirectUri must be an http(s) URL without credentials, query or fragment.");
        }
        return normalized;
    }

    /** Plain http(s) URL without credentials, query or fragment; http is allowed for loopback only. */
    public static boolean validUrl(String url) {
        if (url == null || url.isBlank() || url.length() > 500) {
            return false;
        }
        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            String host = uri.getHost();
            if (host == null
                    || host.isBlank()
                    || uri.getUserInfo() != null
                    || uri.getQuery() != null
                    || uri.getFragment() != null) {
                return false;
            }
            if ("https".equals(scheme)) {
                return true;
            }
            boolean loopback = "localhost".equalsIgnoreCase(host)
                    || "127.0.0.1".equals(host)
                    || "::1".equals(host)
                    || "[::1]".equals(host);
            return "http".equals(scheme) && loopback;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    /** The platform-setting key/value pairs representing this configuration. */
    public Map<String, String> toSettingMap() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put(ENABLED_KEY, String.valueOf(enabled));
        map.put(ISSUER_KEY, issuer);
        map.put(CLIENT_ID_KEY, clientId);
        map.put(AUTHORIZATION_ENDPOINT_KEY, authorizationEndpoint);
        map.put(TOKEN_ENDPOINT_KEY, tokenEndpoint);
        map.put(JWKS_URI_KEY, jwksUri);
        map.put(USERNAME_CLAIM_KEY, usernameClaim);
        map.put(DEFAULT_ROLE_KEY, defaultRole);
        map.put(AUTO_PROVISION_KEY, String.valueOf(autoProvision));
        map.put(REDIRECT_URI_KEY, redirectUri);
        return map;
    }

    private static String strip(String value) {
        return value == null ? "" : value.strip();
    }

    private static ForgeXException invalid(String message) {
        return new ForgeXException(ApiErrorCode.VALIDATION_FAILED, message);
    }
}
