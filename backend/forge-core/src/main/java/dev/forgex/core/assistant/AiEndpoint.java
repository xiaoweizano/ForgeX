package dev.forgex.core.assistant;

import java.util.Objects;

/**
 * One administrator-configured AI endpoint (V3.1, ADR-045): an OpenAI-compatible chat completions
 * API. The API key authenticates against the endpoint; it is stored deliberately (like registry
 * credentials) and never returned by the API.
 */
public record AiEndpoint(String id, String name, String baseUrl, String apiKey, String model, String promptVersion) {

    public AiEndpoint {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(baseUrl, "baseUrl");
        Objects.requireNonNull(apiKey, "apiKey");
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(promptVersion, "promptVersion");
    }

    /** Administrator-authored values for create/replace; the stored record is derived. */
    public record Definition(String name, String baseUrl, String apiKey, String model, String promptVersion) {}
}
