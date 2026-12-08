package dev.forgex.core.packages;

import java.util.Locale;

/** Kind of extension package. */
public enum PackageType {
    PROVIDER("provider", "provider.yaml"),
    TEMPLATE("template", "template.yaml");

    private final String apiName;
    private final String manifestFilename;

    PackageType(String apiName, String manifestFilename) {
        this.apiName = apiName;
        this.manifestFilename = manifestFilename;
    }

    public String apiName() {
        return apiName;
    }

    /** Exact archive-root filename of the manifest for this package type. */
    public String manifestFilename() {
        return manifestFilename;
    }

    public static PackageType parse(String value) {
        String normalized = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "provider" -> PROVIDER;
            case "template" -> TEMPLATE;
            default -> throw new IllegalArgumentException("Unsupported package type: " + value);
        };
    }
}
