package dev.forgex.core.platform;

import java.time.Instant;
import java.util.Objects;

/** Immutable platform metadata exposed by system information endpoints. */
public record PlatformMetadata(
        String platformVersion,
        RuntimeMode runtimeMode,
        Instant startedAt,
        String manifestSchemaVersion,
        String catalogVersion,
        String generatorVersion,
        boolean buildVerificationEnabled,
        BuildVerificationIsolation buildVerificationIsolation) {

    public PlatformMetadata {
        Objects.requireNonNull(platformVersion, "platformVersion");
        Objects.requireNonNull(runtimeMode, "runtimeMode");
        Objects.requireNonNull(startedAt, "startedAt");
        Objects.requireNonNull(manifestSchemaVersion, "manifestSchemaVersion");
        Objects.requireNonNull(catalogVersion, "catalogVersion");
        Objects.requireNonNull(generatorVersion, "generatorVersion");
        Objects.requireNonNull(buildVerificationIsolation, "buildVerificationIsolation");
    }
}
