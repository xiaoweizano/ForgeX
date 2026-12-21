package dev.forgex.repository.packages;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.packages.LifecycleStatus;
import dev.forgex.core.packages.PackageSourceRow;
import dev.forgex.core.packages.PackageSourceType;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.ProviderInstallation;
import dev.forgex.core.packages.ProviderPackageRecord;
import dev.forgex.core.packages.TrustLevel;
import dev.forgex.core.packages.ValidationStatus;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.core.shared.PageRequest;
import dev.forgex.core.validator.PackageFileEntry;
import dev.forgex.repository.migration.ClasspathMigrationSource;
import dev.forgex.repository.migration.DatabaseMigrator;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class PackageRepositoriesTest {

    private static final Instant NOW = Instant.parse("2026-12-07T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @TempDir
    Path tempDir;

    private JdbcProviderPackageRepository providers;
    private JdbcPackageInstallation installation;
    private JdbcPackageFileRepository files;
    private JdbcAuditEventRepository audit;
    private JdbcPackageSourceRepository sources;

    @BeforeEach
    void setUp() {
        DataSource dataSource = sqliteDataSource();
        new DatabaseMigrator(dataSource, DatabaseDialect.SQLITE, new ClasspathMigrationSource(), CLOCK).migrate();
        providers = new JdbcProviderPackageRepository(dataSource, DatabaseDialect.SQLITE);
        installation = new JdbcPackageInstallation(dataSource, DatabaseDialect.SQLITE);
        files = new JdbcPackageFileRepository(dataSource);
        audit = new JdbcAuditEventRepository(dataSource, DatabaseDialect.SQLITE);
        sources = new JdbcPackageSourceRepository(dataSource);
    }

    @Test
    void installsProviderAtomicallyAndReadsItBack() {
        ProviderInstallation installationCommand = installation("1.0.0", true);
        installation.install(
                installationCommand,
                sampleFiles(),
                sampleSource(installationCommand.instanceId()),
                sampleAudit("package.import", installationCommand.instanceId()));

        var record = providers
                .findByPackageIdAndVersion("org.example.provider", "1.0.0")
                .orElseThrow();
        assertThat(record.instanceId()).isEqualTo(installationCommand.instanceId());
        assertThat(record.category()).isEqualTo("identity");
        assertThat(record.lifecycleStatus()).isEqualTo(LifecycleStatus.ENABLED);
        assertThat(record.trustLevel()).isEqualTo(TrustLevel.OFFICIAL);
        assertThat(record.capabilitiesJson()).isEqualTo("[\"authentication\"]");
        assertThat(record.tombstoned()).isFalse();

        assertThat(files.findByInstance(record.instanceId()))
                .extracting(PackageFileEntry::path)
                .containsExactly("provider.yaml", "templates/a.yml");
        assertThat(sources.findByInstance(record.instanceId()).orElseThrow().sourceType())
                .isEqualTo(PackageSourceType.BUILTIN);
    }

    @Test
    void enableDisablesOtherVersionsAndTombstoneHidesVersions() {
        installVersion("1.0.0", LifecycleStatus.ENABLED);
        installVersion("1.1.0", LifecycleStatus.DISABLED);

        var latest = providers
                .findByPackageIdAndVersion("org.example.provider", "1.1.0")
                .orElseThrow();
        providers.updateLifecycle(latest.instanceId(), LifecycleStatus.ENABLED, TrustLevel.USER_APPROVED, NOW);
        int disabled = providers.disableOthers("org.example.provider", latest.instanceId(), NOW);

        assertThat(disabled).isEqualTo(1);
        assertThat(providers.listVersions("org.example.provider"))
                .extracting(ProviderPackageRecord::version)
                .containsExactly("1.1.0", "1.0.0");

        providers.tombstone(latest.instanceId(), NOW);
        assertThat(providers
                        .findByPackageIdAndVersion("org.example.provider", "1.1.0")
                        .orElseThrow()
                        .tombstoned())
                .isTrue();
        assertThat(providers.listVersions("org.example.provider"))
                .extracting(ProviderPackageRecord::version)
                .containsExactly("1.0.0");
    }

    @Test
    void listPackageIdsAppliesFiltersAndPagination() {
        installVersion("1.0.0", LifecycleStatus.ENABLED);

        var all = providers.listPackageIds(new PageRequest(1, 10), null, null, null, true);
        assertThat(all.items()).containsExactly("org.example.provider");
        assertThat(all.totalItems()).isEqualTo(1);

        var category = providers.listPackageIds(new PageRequest(1, 10), "authorization", null, null, true);
        assertThat(category.items()).isEmpty();

        var capability = providers.listPackageIds(new PageRequest(1, 10), null, "authentication", null, true);
        assertThat(capability.items()).containsExactly("org.example.provider");

        var otherCapability = providers.listPackageIds(new PageRequest(1, 10), null, "data-scope", null, true);
        assertThat(otherCapability.items()).isEmpty();

        var search = providers.listPackageIds(new PageRequest(1, 10), null, null, "example prov", true);
        assertThat(search.items()).containsExactly("org.example.provider");

        var escaped = providers.listPackageIds(new PageRequest(1, 10), null, null, "%", true);
        assertThat(escaped.items()).isEmpty();
    }

    private void installVersion(String version, LifecycleStatus lifecycle) {
        ProviderInstallation command = installation(version, lifecycle == LifecycleStatus.ENABLED);
        installation.install(
                command,
                sampleFiles(),
                sampleSource(command.instanceId()),
                sampleAudit("package.import", command.instanceId()));
    }

    private ProviderInstallation installation(String version, boolean officialEnabled) {
        String manifestJson = "{\"id\":\"org.example.provider\",\"version\":\"" + version + "\",\"compatibility\":{}}";
        return new ProviderInstallation(
                "01J" + version.replace('.', '0') + "EXAMPLEPROVIDER",
                "org.example.provider",
                version,
                "1",
                "Example Provider",
                "Example provider for repository tests.",
                "Apache-2.0",
                "identity",
                manifestJson,
                "a".repeat(64),
                "providers/" + version + ".zip",
                "b".repeat(64),
                1024,
                2,
                ValidationStatus.VALID,
                "{\"diagnostics\":[]}",
                officialEnabled ? LifecycleStatus.ENABLED : LifecycleStatus.DISABLED,
                officialEnabled ? TrustLevel.OFFICIAL : TrustLevel.UNTRUSTED,
                ">=0.1.0 <1.0.0",
                "system",
                dev.forgex.core.packages.PackageVisibility.SHARED,
                "[\"authentication\"]",
                NOW);
    }

    private List<PackageFileEntry> sampleFiles() {
        return List.of(
                new PackageFileEntry("provider.yaml", "c".repeat(64), 10),
                new PackageFileEntry("templates/a.yml", "d".repeat(64), 12));
    }

    private PackageSourceRow sampleSource(String instanceId) {
        return new PackageSourceRow(
                "01JSOURCE" + instanceId,
                instanceId,
                PackageType.PROVIDER,
                PackageSourceType.BUILTIN,
                null,
                null,
                null,
                NOW);
    }

    private AuditEvent sampleAudit(String eventType, String instanceId) {
        return new AuditEvent("01JAUDIT" + instanceId, eventType, "system", "package", instanceId, "{}", null, NOW);
    }

    private DataSource sqliteDataSource() {
        SQLiteDataSource dataSource = new SQLiteDataSource();
        String path = tempDir.resolve("test.db").toAbsolutePath().toString().replace('\\', '/');
        dataSource.setUrl("jdbc:sqlite:" + path + "?busy_timeout=5000&foreign_keys=true");
        return dataSource;
    }
}
