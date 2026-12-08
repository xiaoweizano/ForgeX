package dev.forgex.api.system;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.platform.BuildVerificationIsolation;
import dev.forgex.core.platform.DatabaseDiagnostics;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.core.platform.PlatformMetadata;
import dev.forgex.core.platform.RuntimeMode;
import dev.forgex.core.platform.SettingsSnapshot;
import dev.forgex.core.platform.StorageAreaUsage;
import dev.forgex.core.platform.StorageDiagnostics;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class SystemStatusServiceTest {

    private static final Instant STARTED_AT = Instant.parse("2026-12-05T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-05T00:01:00Z"), ZoneOffset.UTC);

    @Test
    void reportsHealthyPlatformAndDiagnostics() {
        SystemStatusService service = new SystemStatusService(
                () -> new DatabaseDiagnostics(DatabaseDialect.SQLITE, "001", true),
                () -> storage(true, true),
                metadata(),
                CLOCK);

        HealthResponse health = service.health();
        assertThat(health.status()).isEqualTo("UP");
        assertThat(health.runtimeMode()).isEqualTo("local");
        assertThat(health.uptimeSeconds()).isEqualTo(60);
        assertThat(health.checks()).extracting(HealthResponse.HealthCheck::name).containsExactly("database", "storage");
        assertThat(health.checks().get(0).detail()).isEqualTo("schema 001");
        assertThat(health.checks().get(1).detail()).isEqualTo("writable");

        SystemInfoResponse info = service.info();
        assertThat(info.database().dialect()).isEqualTo("sqlite");
        assertThat(info.database().status()).isEqualTo("UP");
        assertThat(info.storage().kind()).isEqualTo("filesystem");
        assertThat(info.storage().freeBytes()).isEqualTo(4_096);
        assertThat(info.buildVerification().isolation()).isEqualTo("disabled");

        StorageDiagnosticsResponse storage = service.storage();
        assertThat(storage.areas()).hasSize(1);
        assertThat(storage.areas().get(0).name()).isEqualTo("artifacts");
        assertThat(storage.areas().get(0).fileCount()).isEqualTo(2);
    }

    @Test
    void degradesHealthWhenDependenciesFail() {
        SystemStatusService service = new SystemStatusService(
                () -> new DatabaseDiagnostics(DatabaseDialect.POSTGRESQL, null, false),
                () -> storage(false, false),
                metadata(),
                CLOCK);

        HealthResponse health = service.health();

        assertThat(health.status()).isEqualTo("DEGRADED");
        assertThat(health.checks().get(0).status()).isEqualTo("DOWN");
        assertThat(health.checks().get(0).detail()).isEqualTo("unavailable");
        assertThat(health.checks().get(1).detail()).isEqualTo("unavailable");
    }

    @Test
    void exposesSafeSettingsView() {
        SystemStatusService service = new SystemStatusService(
                () -> new DatabaseDiagnostics(DatabaseDialect.SQLITE, "001", true),
                () -> storage(true, true),
                metadata(),
                CLOCK);
        SettingsSnapshot settings = new SettingsSnapshot(30, 20_971_520L, 5_000, 600, List.of("https://example.test"));

        PlatformSettingsResponse response = service.settings(settings);

        assertThat(response.runtimeMode()).isEqualTo("local");
        assertThat(response.artifactRetentionDays()).isEqualTo(30);
        assertThat(response.buildVerificationEnabled()).isFalse();
        assertThat(response.corsAllowedOrigins()).containsExactly("https://example.test");
    }

    private static PlatformMetadata metadata() {
        return new PlatformMetadata(
                "0.1.0-SNAPSHOT",
                RuntimeMode.LOCAL,
                STARTED_AT,
                "1",
                "2026.12.1",
                "0.1.0-SNAPSHOT",
                false,
                BuildVerificationIsolation.DISABLED);
    }

    private static StorageDiagnostics storage(boolean available, boolean writable) {
        return new StorageDiagnostics(
                available, writable, 10_000, 4_096, List.of(new StorageAreaUsage("artifacts", 2, 42)), List.of());
    }
}
