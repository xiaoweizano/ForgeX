package dev.forgex.api.system;

import dev.forgex.core.platform.DatabaseDiagnostics;
import dev.forgex.core.platform.DatabaseDiagnosticsPort;
import dev.forgex.core.platform.PlatformMetadata;
import dev.forgex.core.platform.SettingsSnapshot;
import dev.forgex.core.platform.StorageDiagnostics;
import dev.forgex.core.platform.StorageDiagnosticsPort;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.stereotype.Service;

/** Application service assembling system diagnostics from ports and platform metadata. */
@Service
public class SystemStatusService {

    private final DatabaseDiagnosticsPort databaseDiagnostics;
    private final StorageDiagnosticsPort storageDiagnostics;
    private final PlatformMetadata metadata;
    private final Clock clock;

    public SystemStatusService(
            DatabaseDiagnosticsPort databaseDiagnostics,
            StorageDiagnosticsPort storageDiagnostics,
            PlatformMetadata metadata,
            Clock clock) {
        this.databaseDiagnostics = databaseDiagnostics;
        this.storageDiagnostics = storageDiagnostics;
        this.metadata = metadata;
        this.clock = clock;
    }

    public HealthResponse health() {
        DatabaseDiagnostics database = databaseDiagnostics.diagnose();
        StorageDiagnostics storage = storageDiagnostics.diagnose();
        boolean storageUp = storage.available() && storage.writable();
        String databaseStatus = database.up() ? "UP" : "DOWN";
        String storageStatus = storageUp ? "UP" : "DOWN";
        String overall = database.up() && storageUp ? "UP" : "DEGRADED";
        List<HealthResponse.HealthCheck> checks = List.of(
                new HealthResponse.HealthCheck("database", databaseStatus, databaseDetail(database)),
                new HealthResponse.HealthCheck("storage", storageStatus, storageDetail(storage)));
        long uptimeSeconds = Math.max(
                0L, Duration.between(metadata.startedAt(), clock.instant()).toSeconds());
        return new HealthResponse(
                overall,
                metadata.platformVersion(),
                metadata.runtimeMode().apiName(),
                metadata.startedAt(),
                uptimeSeconds,
                checks);
    }

    public SystemInfoResponse info() {
        DatabaseDiagnostics database = databaseDiagnostics.diagnose();
        StorageDiagnostics storage = storageDiagnostics.diagnose();
        return new SystemInfoResponse(
                metadata.platformVersion(),
                metadata.runtimeMode().apiName(),
                metadata.manifestSchemaVersion(),
                metadata.catalogVersion(),
                metadata.generatorVersion(),
                new SystemInfoResponse.DatabaseInfo(
                        database.dialect().apiName(), database.schemaVersion(), database.up() ? "UP" : "DOWN"),
                new SystemInfoResponse.StorageSummary(
                        "filesystem", storage.writable(), storage.available() ? storage.usableBytes() : null),
                new SystemInfoResponse.BuildVerificationInfo(
                        metadata.buildVerificationEnabled(),
                        metadata.buildVerificationIsolation().apiName()));
    }

    public StorageDiagnosticsResponse storage() {
        StorageDiagnostics diagnostics = storageDiagnostics.diagnose();
        List<StorageDiagnosticsResponse.StorageAreaResponse> areas = diagnostics.areas().stream()
                .map(area -> new StorageDiagnosticsResponse.StorageAreaResponse(
                        area.area(), area.fileCount(), area.sizeBytes()))
                .toList();
        return new StorageDiagnosticsResponse(
                diagnostics.available(),
                diagnostics.writable(),
                diagnostics.totalBytes(),
                diagnostics.usableBytes(),
                areas,
                diagnostics.messages());
    }

    public PlatformSettingsResponse settings(SettingsSnapshot settings) {
        return new PlatformSettingsResponse(
                metadata.runtimeMode().apiName(),
                settings.artifactRetentionDays(),
                settings.maxPackageArchiveBytes(),
                settings.maxPackageEntries(),
                metadata.buildVerificationEnabled(),
                settings.buildVerificationTimeoutSeconds(),
                settings.corsAllowedOrigins());
    }

    private static String databaseDetail(DatabaseDiagnostics database) {
        if (!database.up()) {
            return "unavailable";
        }
        return database.schemaVersion() == null ? "schema uninitialized" : "schema " + database.schemaVersion();
    }

    private static String storageDetail(StorageDiagnostics storage) {
        if (!storage.available()) {
            return "unavailable";
        }
        return storage.writable() ? "writable" : "read-only";
    }
}
