package dev.forgex.core.platform;

/** Supported relational database dialects. */
public enum DatabaseDialect {
    SQLITE("sqlite"),
    POSTGRESQL("postgresql");

    private final String apiName;

    DatabaseDialect(String apiName) {
        this.apiName = apiName;
    }

    public String apiName() {
        return apiName;
    }
}
