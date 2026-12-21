package dev.forgex.core.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Private package registries (V2.2, ADR-043): administrator-configured remote ForgeX instances
 * that members can browse and pull packages from. Registries live in
 * {@code package.registry.<id>} platform settings; configuration changes are audited. Importing
 * runs the normal archive/manifest validation pipeline — registry packages arrive DISABLED +
 * UNTRUSTED (members: private submissions; administrators and local mode: shared) exactly like a
 * ZIP upload.
 */
public class PrivateRegistryService {

    private static final String PREFIX = "package.registry.";
    private static final Pattern ID_PATTERN = Pattern.compile("^[a-z][a-z0-9-]{0,63}$");
    private static final int MAX_LIST = 200;

    private final PlatformSettingRepository settingRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public PrivateRegistryService(
            PlatformSettingRepository settingRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.settingRepository = settingRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    /** All configured registries, sorted by id. Passwords stay in the settings store. */
    public List<PrivateRegistry> list() {
        List<PrivateRegistry> registries = new ArrayList<>();
        for (Map.Entry<String, String> entry : new TreeMap<>(settingRepository.findAll()).entrySet()) {
            if (entry.getKey().startsWith(PREFIX)) {
                registries.add(parse(entry.getKey().substring(PREFIX.length()), entry.getValue()));
            }
        }
        return registries.stream().limit(MAX_LIST).toList();
    }

    public Optional<PrivateRegistry> find(String registryId) {
        if (registryId == null || !ID_PATTERN.matcher(registryId).matches()) {
            return Optional.empty();
        }
        String value = settingRepository.findAll().get(PREFIX + registryId);
        return value == null ? Optional.empty() : Optional.of(parse(registryId, value));
    }

    /** Creates or replaces one registry configuration; audited. */
    public PrivateRegistry save(
            String registryId, PrivateRegistry.Definition definition, String actor, String traceId) {
        if (registryId == null || !ID_PATTERN.matcher(registryId).matches()) {
            throw invalid("registry id must be a lowercase kebab token (e.g. corp-registry).");
        }
        if (definition == null) {
            throw invalid("A registry definition is required.");
        }
        String name = definition.name() == null ? "" : definition.name().strip();
        if (name.isEmpty() || name.length() > 120) {
            throw invalid("name is required and must be at most 120 characters.");
        }
        String baseUrl = normalizeBaseUrl(definition.baseUrl());
        String username =
                definition.username() == null ? "" : definition.username().strip();
        if (username.isEmpty() || username.length() > 64) {
            throw invalid("username is required (at most 64 characters) and authenticates against the remote server.");
        }
        String password = definition.password() == null ? "" : definition.password();
        if (password.isEmpty() || password.length() > 200) {
            throw invalid("password is required (at most 200 characters) and authenticates against the remote server.");
        }
        Instant now = clock.instant();
        settingRepository.put(
                PREFIX + registryId,
                Json.toJson(new StoredRegistry(name, baseUrl, username, password, now.toString())));
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "settings.registries",
                actor == null || actor.isBlank() ? "local-operator" : actor,
                "registry",
                registryId,
                Json.toJson(Map.of("registryId", registryId, "baseUrl", baseUrl, "action", "save")),
                traceId,
                now));
        return new PrivateRegistry(registryId, name, baseUrl, username, password);
    }

    /** Removes one registry configuration; returns false when it does not exist. Audited. */
    public boolean delete(String registryId, String actor, String traceId) {
        if (registryId == null || !ID_PATTERN.matcher(registryId).matches()) {
            return false;
        }
        if (settingRepository.findAll().get(PREFIX + registryId) == null) {
            return false;
        }
        settingRepository.delete(PREFIX + registryId);
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "settings.registries.delete",
                actor == null || actor.isBlank() ? "local-operator" : actor,
                "registry",
                registryId,
                Json.toJson(Map.of("registryId", registryId)),
                traceId,
                clock.instant()));
        return true;
    }

    /** baseUrl must be https (loopback http allowed) without credentials, query or fragment. */
    static String normalizeBaseUrl(String raw) {
        String value = raw == null ? "" : raw.strip();
        if (value.isEmpty()) {
            throw invalid("baseUrl is required.");
        }
        URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException e) {
            throw invalid("baseUrl is not a valid URL.");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(java.util.Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(java.util.Locale.ROOT);
        boolean loopback =
                host.equals("localhost") || host.equals("127.0.0.1") || host.equals("[::1]") || host.equals("::1");
        if (!scheme.equals("https") && !(scheme.equals("http") && loopback)) {
            throw invalid("baseUrl must be an https URL (http is accepted for localhost only).");
        }
        if (uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
            throw invalid("baseUrl must not contain credentials, a query or a fragment.");
        }
        if (uri.getPort() != -1 && (uri.getPort() < 1 || uri.getPort() > 65535)) {
            throw invalid("baseUrl has an invalid port.");
        }
        String normalized = value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
        return normalized;
    }

    private static PrivateRegistry parse(String id, String json) {
        StoredRegistry stored = Json.convert(Json.parseJson(json), StoredRegistry.class);
        return new PrivateRegistry(id, stored.name(), stored.baseUrl(), stored.username(), stored.password());
    }

    private static ForgeXException invalid(String message) {
        return new ForgeXException(ApiErrorCode.VALIDATION_FAILED, message);
    }

    /** Settings JSON shape (password is stored deliberately: it authenticates the remote server). */
    record StoredRegistry(String name, String baseUrl, String username, String password, String updatedAt) {}
}
