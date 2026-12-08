package dev.forgex.api.system;

import java.util.Objects;

/** Platform metadata and dependency summary. */
public record SystemInfoResponse(
        String platformVersion,
        String runtimeMode,
        String manifestSchemaVersion,
        String catalogVersion,
        String generatorVersion,
        DatabaseInfo database,
        StorageSummary storage,
        BuildVerificationInfo buildVerification) {

    public SystemInfoResponse {
        Objects.requireNonNull(platformVersion, "platformVersion");
        Objects.requireNonNull(runtimeMode, "runtimeMode");
        Objects.requireNonNull(manifestSchemaVersion, "manifestSchemaVersion");
        Objects.requireNonNull(catalogVersion, "catalogVersion");
        Objects.requireNonNull(generatorVersion, "generatorVersion");
        Objects.requireNonNull(database, "database");
        Objects.requireNonNull(storage, "storage");
        Objects.requireNonNull(buildVerification, "buildVerification");
    }

    public record DatabaseInfo(String dialect, String schemaVersion, String status) {

        public DatabaseInfo {
            Objects.requireNonNull(dialect, "dialect");
            Objects.requireNonNull(status, "status");
        }
    }

    public record StorageSummary(String kind, boolean writable, Long freeBytes) {

        public StorageSummary {
            Objects.requireNonNull(kind, "kind");
        }
    }

    public record BuildVerificationInfo(boolean enabled, String isolation) {

        public BuildVerificationInfo {
            Objects.requireNonNull(isolation, "isolation");
        }
    }
}
