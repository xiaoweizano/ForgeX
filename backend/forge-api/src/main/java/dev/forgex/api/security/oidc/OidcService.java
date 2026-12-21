package dev.forgex.api.security.oidc;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.api.config.ForgeXSecurityProperties;
import dev.forgex.api.security.SessionStore;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.Json;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import dev.forgex.core.users.AppUser;
import dev.forgex.core.users.UserRole;
import dev.forgex.core.users.UserService;
import dev.forgex.core.users.UserStatus;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * OIDC single sign-on (V2.1): authorization-code flow with state/nonce protection. The
 * authorization URL sends the browser to the identity provider; the callback exchanges the code at
 * the token endpoint (client secret from configuration, never from the settings table), verifies
 * the ID token through {@link OidcTokenVerifier}, maps the identity to a ForgeX account (optional
 * auto-provisioning with the configured default role) and starts the regular session cookie.
 */
public class OidcService {

    private static final Duration STATE_TTL = Duration.ofMinutes(10);
    private static final Pattern USERNAME = Pattern.compile("^[a-z][a-z0-9._-]{2,63}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Exchanges an authorization code at the token endpoint and returns the token response JSON. */
    public interface TokenExchanger {
        String exchange(String tokenEndpoint, Map<String, String> form);
    }

    private final PlatformSettingRepository settingRepository;
    private final UserService userService;
    private final SessionStore sessions;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;
    private final OidcTokenVerifier tokenVerifier;
    private final TokenExchanger tokenExchanger;
    private final ForgeXSecurityProperties securityProperties;
    private final Map<String, PendingLogin> pending = new ConcurrentHashMap<>();

    public OidcService(
            PlatformSettingRepository settingRepository,
            UserService userService,
            SessionStore sessions,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock,
            OidcTokenVerifier tokenVerifier,
            TokenExchanger tokenExchanger,
            ForgeXSecurityProperties securityProperties) {
        this.settingRepository = settingRepository;
        this.userService = userService;
        this.sessions = sessions;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
        this.tokenVerifier = tokenVerifier;
        this.tokenExchanger = tokenExchanger;
        this.securityProperties = securityProperties;
    }

    private record PendingLogin(String nonce, String redirect, String redirectUri, Instant createdAt) {}

    /** Public view of the SSO configuration (never exposes the client secret). */
    public record Status(boolean enabled, boolean clientSecretConfigured, String issuer) {}

    /** Starts a login: returns the authorization URL to redirect the browser to. */
    public String authorizationUrl(OidcSettings settings, String redirect, String redirectUri) {
        prunePending();
        String state = randomToken();
        String nonce = randomToken();
        pending.put(state, new PendingLogin(nonce, safeRedirect(redirect), redirectUri, clock.instant()));
        StringBuilder url = new StringBuilder(settings.authorizationEndpoint());
        url.append(settings.authorizationEndpoint().contains("?") ? '&' : '?');
        url.append("response_type=code")
                .append("&client_id=")
                .append(encode(settings.clientId()))
                .append("&redirect_uri=")
                .append(encode(redirectUri))
                .append("&scope=")
                .append(encode("openid profile email"))
                .append("&state=")
                .append(encode(state))
                .append("&nonce=")
                .append(encode(nonce));
        return url.toString();
    }

    /** Completes the login: validates state, exchanges the code, verifies the token and starts a session. */
    public CallbackResult complete(String code, String state, String error) {
        PendingLogin login = state == null ? null : pending.remove(state);
        if (error != null && !error.isBlank()) {
            audit("auth.oidc.login.failed", "unknown", "provider returned error: " + error);
            return new CallbackResult(
                    null,
                    login == null ? "/" : login.redirect(),
                    "Sign-in was cancelled or rejected by the identity provider.");
        }
        if (login == null || login.createdAt().plus(STATE_TTL).isBefore(clock.instant())) {
            audit("auth.oidc.login.failed", "unknown", "unknown or expired state");
            return new CallbackResult(null, "/", "The sign-in request expired. Try again.");
        }
        if (code == null || code.isBlank()) {
            audit("auth.oidc.login.failed", "unknown", "missing authorization code");
            return new CallbackResult(null, login.redirect(), "The identity provider returned no authorization code.");
        }
        OidcSettings settings = settings();
        try {
            String tokenResponse = exchangeCode(settings, code, login.redirectUri());
            JsonNode tokens = Json.parseJson(tokenResponse);
            String idToken = tokens.path("id_token").asText("");
            OidcTokenVerifier.VerifiedToken verified = tokenVerifier.verify(idToken, settings, login.nonce());
            AppUser user = mapUser(settings, verified);
            SessionStore.Session session =
                    sessions.create(user.id(), user.username(), user.role().name());
            audit("auth.oidc.login", user.username(), "login via " + verified.issuer());
            return new CallbackResult(session, login.redirect(), null);
        } catch (ForgeXException e) {
            audit("auth.oidc.login.failed", "unknown", e.getMessage());
            return new CallbackResult(null, login.redirect(), e.getMessage());
        } catch (RuntimeException e) {
            audit("auth.oidc.login.failed", "unknown", "token exchange failed");
            return new CallbackResult(null, login.redirect(), "Sign-in with the identity provider failed.");
        }
    }

    public record CallbackResult(SessionStore.Session session, String redirect, String error) {}

    private String exchangeCode(OidcSettings settings, String code, String redirectUri) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", "authorization_code");
        form.put("code", code);
        form.put("redirect_uri", redirectUri);
        form.put("client_id", settings.clientId());
        if (securityProperties.getOidcClientSecret() != null
                && !securityProperties.getOidcClientSecret().isBlank()) {
            form.put("client_secret", securityProperties.getOidcClientSecret());
        }
        return tokenExchanger.exchange(settings.tokenEndpoint(), form);
    }

    private AppUser mapUser(OidcSettings settings, OidcTokenVerifier.VerifiedToken token) {
        Object rawClaim = token.claims().get(settings.usernameClaim());
        String raw = rawClaim == null ? "" : rawClaim.toString();
        if (raw.isBlank()) {
            raw = stringClaim(token, "email");
        }
        if (raw.isBlank()) {
            raw = stringClaim(token, "preferred_username");
        }
        if (raw.isBlank()) {
            raw = token.subject();
        }
        String username = toPlatformUsername(raw);
        if (username == null) {
            throw new ForgeXException(ApiErrorCode.UNAUTHORIZED, "The identity carries no usable username.");
        }
        Optional<AppUser> existing = userService.list().stream()
                .filter(user -> user.username().equals(username))
                .findFirst();
        AppUser user;
        if (existing.isPresent()) {
            user = existing.get();
        } else if (settings.autoProvision()) {
            UserRole role = userService.list().isEmpty() ? UserRole.ADMIN : UserRole.valueOf(settings.defaultRole());
            user = userService.provisionExternal(username, displayName(token), role);
        } else {
            throw new ForgeXException(
                    ApiErrorCode.UNAUTHORIZED,
                    "No ForgeX account is linked to '" + username + "'. Ask an administrator to create the account.");
        }
        if (user.status() != UserStatus.ACTIVE) {
            throw new ForgeXException(ApiErrorCode.UNAUTHORIZED, "This account is disabled.");
        }
        return user;
    }

    private static String stringClaim(OidcTokenVerifier.VerifiedToken token, String name) {
        Object value = token.claims().get(name);
        return value == null ? "" : value.toString().strip();
    }

    private static String displayName(OidcTokenVerifier.VerifiedToken token) {
        String name = stringClaim(token, "name");
        return name.isBlank() ? null : name;
    }

    /** Normalizes an identity claim into the platform username rules (lowercase, safe characters). */
    static String toPlatformUsername(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.strip().toLowerCase(Locale.ROOT);
        if (value.contains("@")) {
            value = value.substring(0, value.indexOf('@'));
        }
        value = value.replaceAll("[^a-z0-9._-]", "-").replaceAll("^-+", "");
        if (value.isEmpty()) {
            return null;
        }
        if (!Character.isLetter(value.charAt(0))) {
            value = "u-" + value;
        }
        if (value.length() > 64) {
            value = value.substring(0, 64);
        }
        if (value.length() < 3) {
            value = value + "-user";
        }
        return USERNAME.matcher(value).matches() ? value : null;
    }

    public OidcSettings settings() {
        return OidcSettings.parse(settingRepository.findAll());
    }

    public Status status() {
        OidcSettings settings = settings();
        String secret = securityProperties.getOidcClientSecret();
        return new Status(settings.enabled(), secret != null && !secret.isBlank(), settings.issuer());
    }

    public void saveSettings(OidcSettings settings, String actor, String traceId) {
        OidcSettings validated = OidcSettings.validate(settings);
        validated.toSettingMap().forEach(settingRepository::put);
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "settings.sso-oidc",
                actor == null || actor.isBlank() ? "system" : actor,
                "settings",
                "sso-oidc",
                Json.toJson(Map.of(
                        "enabled", validated.enabled(),
                        "issuer", validated.issuer(),
                        "clientId", validated.clientId(),
                        "autoProvision", validated.autoProvision(),
                        "defaultRole", validated.defaultRole())),
                traceId,
                clock.instant()));
    }

    private void prunePending() {
        Instant cutoff = clock.instant().minus(STATE_TTL);
        pending.entrySet().removeIf(entry -> entry.getValue().createdAt().isBefore(cutoff));
    }

    private void audit(String eventType, String actor, String outcome) {
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                eventType,
                actor,
                "security",
                actor,
                Json.toJson(Map.of("outcome", outcome)),
                null,
                clock.instant()));
    }

    private static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /** Only relative in-app redirect targets are allowed after the callback. */
    static String safeRedirect(String redirect) {
        if (redirect == null || redirect.isBlank() || !redirect.startsWith("/") || redirect.startsWith("//")) {
            return "/";
        }
        return redirect;
    }

    /** Default token exchange: form-encoded POST with a bounded timeout. */
    public static TokenExchanger defaultTokenExchanger() {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        return (tokenEndpoint, form) -> {
            StringBuilder body = new StringBuilder();
            form.forEach((key, value) -> {
                if (body.length() > 0) {
                    body.append('&');
                }
                body.append(encode(key)).append('=').append(encode(value));
            });
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(tokenEndpoint))
                        .timeout(Duration.ofSeconds(10))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .header("Accept", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                        .build();
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() != 200) {
                    throw new IllegalStateException("Token endpoint returned status " + response.statusCode());
                }
                return response.body();
            } catch (java.io.IOException e) {
                throw new IllegalStateException("Token exchange failed", e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Token exchange interrupted", e);
            }
        };
    }
}
