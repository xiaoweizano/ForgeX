package dev.forgex.core.platform;

/** Storage areas reported by diagnostics and used by the filesystem storage adapter. */
public enum StorageArea {
    PACKAGES("packages"),
    WORKSPACES("workspaces"),
    ARTIFACTS("artifacts"),
    BACKUPS("backups"),
    LOGS("logs");

    private final String apiName;

    StorageArea(String apiName) {
        this.apiName = apiName;
    }

    public String apiName() {
        return apiName;
    }
}
