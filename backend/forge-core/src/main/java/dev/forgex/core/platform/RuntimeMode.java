package dev.forgex.core.platform;

import java.util.Locale;

/** Deployment profile. Local is single-user and loopback-bound; server requires authentication. */
public enum RuntimeMode {
    LOCAL("local"),
    SERVER("server");

    private final String apiName;

    RuntimeMode(String apiName) {
        this.apiName = apiName;
    }

    public String apiName() {
        return apiName;
    }

    public static RuntimeMode parse(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Runtime mode must not be null");
        }
        String normalized = value.strip().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "local" -> LOCAL;
            case "server" -> SERVER;
            default -> throw new IllegalArgumentException("Unsupported runtime mode: " + value);
        };
    }
}
