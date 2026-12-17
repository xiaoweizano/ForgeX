package dev.forgex.core.packages.git;

import java.util.Objects;

/**
 * Feature switches for Git package import. {@code allowFileScheme} follows the runtime mode
 * (local only); network fetches use https and are governed by the fetcher's limits.
 */
public record GitImportSettings(boolean enabled, boolean allowFileScheme) {

    public GitImportSettings {
        Objects.requireNonNull(enabled, "enabled");
        Objects.requireNonNull(allowFileScheme, "allowFileScheme");
    }
}
