package dev.forgex.core.assistant;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.Json;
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
 * AI endpoint configuration (V3.1, ADR-045): administrator-configured OpenAI-compatible chat
 * endpoints stored as {@code ai.endpoint.<id>} settings. Configuration changes are audited; the
 * API key is stored deliberately and never returned by the API. Without a configured endpoint the
 * assistant feature stays off (`AI_NOT_CONFIGURED`).
 */
public class AiEndpointService {

    private static final String PREFIX = "ai.endpoint.";
    private static final Pattern ID_PATTERN = Pattern.compile("^[a-z][a-z0-9-]{0,63}$");
    private static final Pattern MODEL_PATTERN = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._/:\\-]{0,119}$");
    private static final int MAX_LIST = 50;

    private final PlatformSettingRepository settingRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public AiEndpointService(
            PlatformSettingRepository settingRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.settingRepository = settingRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    /** All configured endpoints, sorted by id. API keys stay in the settings store. */
    public List<AiEndpoint> list() {
        List<AiEndpoint> endpoints = new ArrayList<>();
        for (Map.Entry<String, String> entry : new TreeMap<>(settingRepository.findAll()).entrySet()) {
            if (entry.getKey().startsWith(PREFIX)) {
                endpoints.add(parse(entry.getKey().substring(PREFIX.length()), entry.getValue()));
            }
        }
        return endpoints.stream().limit(MAX_LIST).toList();
    }

    public Optional<AiEndpoint> find(String endpointId) {
        if (endpointId == null || !ID_PATTERN.matcher(endpointId).matches()) {
            return Optional.empty();
        }
        String value = settingRepository.findAll().get(PREFIX + endpointId);
        return value == null ? Optional.empty() : Optional.of(parse(endpointId, value));
    }

    /** Creates or replaces one endpoint configuration; audited. */
    public AiEndpoint save(String endpointId, AiEndpoint.Definition definition, String actor, String traceId) {
        if (endpointId == null || !ID_PATTERN.matcher(endpointId).matches()) {
            throw invalid("endpoint id must be a lowercase kebab token (e.g. internal-llm).");
        }
        if (definition == null) {
            throw invalid("An endpoint definition is required.");
        }
        String name = definition.name() == null ? "" : definition.name().strip();
        if (name.isEmpty() || name.length() > 120) {
            throw invalid("name is required and must be at most 120 characters.");
        }
        String baseUrl = normalizeBaseUrl(definition.baseUrl());
        String apiKey = definition.apiKey() == null ? "" : definition.apiKey();
        if (apiKey.isEmpty() || apiKey.length() > 400) {
            throw invalid("apiKey is required (at most 400 characters) and authenticates against the endpoint.");
        }
        String model = definition.model() == null ? "" : definition.model().strip();
        if (model.isEmpty() || !MODEL_PATTERN.matcher(model).matches()) {
            throw invalid("model is required (e.g. qwen2.5:14b or gpt-4o-mini).");
        }
        String promptVersion = definition.promptVersion() == null
                ? ""
                : definition.promptVersion().strip();
        if (promptVersion.isEmpty() || promptVersion.length() > 40) {
            throw invalid("promptVersion is required (at most 40 characters).");
        }
        Instant now = clock.instant();
        settingRepository.put(
                PREFIX + endpointId,
                Json.toJson(new StoredEndpoint(name, baseUrl, apiKey, model, promptVersion, now.toString())));
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "settings.ai-endpoints",
                actor == null || actor.isBlank() ? "local-operator" : actor,
                "ai-endpoint",
                endpointId,
                Json.toJson(Map.of("endpointId", endpointId, "baseUrl", baseUrl, "model", model)),
                traceId,
                now));
        return new AiEndpoint(endpointId, name, baseUrl, apiKey, model, promptVersion);
    }

    /** Removes one endpoint configuration; returns false when it does not exist. Audited. */
    public boolean delete(String endpointId, String actor, String traceId) {
        if (endpointId == null || !ID_PATTERN.matcher(endpointId).matches()) {
            return false;
        }
        if (settingRepository.findAll().get(PREFIX + endpointId) == null) {
            return false;
        }
        settingRepository.delete(PREFIX + endpointId);
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "settings.ai-endpoints.delete",
                actor == null || actor.isBlank() ? "local-operator" : actor,
                "ai-endpoint",
                endpointId,
                Json.toJson(Map.of("endpointId", endpointId)),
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
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private static AiEndpoint parse(String id, String json) {
        StoredEndpoint stored = Json.convert(Json.parseJson(json), StoredEndpoint.class);
        return new AiEndpoint(
                id, stored.name(), stored.baseUrl(), stored.apiKey(), stored.model(), stored.promptVersion());
    }

    private static ForgeXException invalid(String message) {
        return new ForgeXException(ApiErrorCode.VALIDATION_FAILED, message);
    }

    /** Settings JSON shape (apiKey stored deliberately: it authenticates the endpoint). */
    record StoredEndpoint(
            String name, String baseUrl, String apiKey, String model, String promptVersion, String updatedAt) {}
}
