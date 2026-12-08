package dev.forgex.core.platform;

/** How generated-project build verification is isolated in the current deployment. */
public enum BuildVerificationIsolation {
    SUBPROCESS("subprocess"),
    SANDBOX_WORKER("sandbox-worker"),
    DISABLED("disabled");

    private final String apiName;

    BuildVerificationIsolation(String apiName) {
        this.apiName = apiName;
    }

    public String apiName() {
        return apiName;
    }
}
