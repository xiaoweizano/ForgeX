package dev.forgex.app.config;

import dev.forgex.api.config.ForgeXWebProperties;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.common.id.UlidIdGenerator;
import dev.forgex.core.platform.BuildVerificationIsolation;
import dev.forgex.core.platform.DatabaseDiagnosticsPort;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.core.platform.PlatformMetadata;
import dev.forgex.core.platform.RuntimeMode;
import dev.forgex.core.platform.SettingsSnapshot;
import dev.forgex.core.platform.StorageDiagnosticsPort;
import dev.forgex.repository.diagnostics.JdbcDatabaseDiagnosticsAdapter;
import dev.forgex.repository.dialect.JdbcUrlDialectDetector;
import dev.forgex.repository.migration.ClasspathMigrationSource;
import dev.forgex.repository.migration.DatabaseMigrator;
import dev.forgex.repository.migration.MigrationResult;
import dev.forgex.storage.FileSystemStorageDiagnosticsAdapter;
import dev.forgex.storage.StorageLayout;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires ports to adapters and runs database migrations during startup. */
@Configuration
public class PlatformConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public IdGenerator idGenerator() {
        return new UlidIdGenerator();
    }

    @Bean
    public StorageLayout storageLayout(ForgeXProperties properties) {
        StorageLayout layout = new StorageLayout(properties.getStorage().getRoot());
        layout.initialize();
        return layout;
    }

    @Bean
    public DatabaseDialect databaseDialect(@Value("${spring.datasource.url:}") String datasourceUrl) {
        return JdbcUrlDialectDetector.detect(datasourceUrl);
    }

    @Bean
    public MigrationResult databaseMigrations(
            DataSource dataSource, DatabaseDialect databaseDialect, StorageLayout storageLayout, Clock clock) {
        return new DatabaseMigrator(dataSource, databaseDialect, new ClasspathMigrationSource(), clock).migrate();
    }

    @Bean
    public DatabaseDiagnosticsPort databaseDiagnosticsPort(DataSource dataSource, DatabaseDialect databaseDialect) {
        return new JdbcDatabaseDiagnosticsAdapter(dataSource, databaseDialect);
    }

    @Bean
    public StorageDiagnosticsPort storageDiagnosticsPort(StorageLayout storageLayout) {
        return new FileSystemStorageDiagnosticsAdapter(storageLayout);
    }

    @Bean
    public PlatformMetadata platformMetadata(
            ForgeXProperties properties, ObjectProvider<BuildProperties> buildProperties, Clock clock) {
        RuntimeMode mode = properties.getRuntime().getMode();
        // Build verification is implemented for local mode (ADR-016); server mode needs a sandbox
        // worker and reports the disabled isolation until then.
        boolean buildVerificationEnabled = mode == dev.forgex.core.platform.RuntimeMode.LOCAL
                && properties.getBuild().getVerification().isEnabled();
        BuildVerificationIsolation isolation =
                buildVerificationEnabled ? BuildVerificationIsolation.SUBPROCESS : BuildVerificationIsolation.DISABLED;
        BuildProperties build = buildProperties.getIfAvailable();
        String version = build == null ? properties.getPlatform().getVersion() : build.getVersion();
        return new PlatformMetadata(
                version,
                mode,
                clock.instant(),
                properties.getPlatform().getManifestSchemaVersion(),
                properties.getPlatform().getCatalogVersion(),
                properties.getPlatform().getGeneratorVersion(),
                buildVerificationEnabled,
                isolation);
    }

    @Bean
    public SettingsSnapshot settingsSnapshot(ForgeXProperties properties, ForgeXWebProperties webProperties) {
        List<String> origins = webProperties.getCors().getAllowedOrigins();
        return new SettingsSnapshot(
                properties.getArtifacts().getRetentionDays(),
                properties.getPackages().getMaxArchiveBytes(),
                properties.getPackages().getMaxEntries(),
                properties.getBuild().getVerification().getTimeoutSeconds(),
                origins == null ? List.of() : List.copyOf(origins));
    }

    @Bean
    public dev.forgex.core.validator.ArchiveLimits archiveLimits(ForgeXProperties properties) {
        return new dev.forgex.core.validator.ArchiveLimits(
                properties.getPackages().getMaxArchiveBytes(),
                properties.getPackages().getMaxEntries(),
                8L * 1024 * 1024,
                64L * 1024 * 1024,
                200);
    }

    @Bean
    public dev.forgex.core.validator.ArchiveInspector archiveInspector() {
        return new dev.forgex.core.validator.ArchiveInspector();
    }

    @Bean
    public dev.forgex.core.validator.ManifestValidator manifestValidator() {
        return new dev.forgex.core.validator.ManifestValidator();
    }

    @Bean
    public dev.forgex.storage.FileSystemPackageBlobStore packageBlobStore(
            dev.forgex.storage.StorageLayout storageLayout, dev.forgex.common.id.IdGenerator idGenerator) {
        return new dev.forgex.storage.FileSystemPackageBlobStore(storageLayout, idGenerator);
    }

    @Bean
    public dev.forgex.core.packages.PackageImportService packageImportService(
            dev.forgex.core.validator.ArchiveInspector archiveInspector,
            dev.forgex.core.validator.ManifestValidator manifestValidator,
            dev.forgex.core.validator.ArchiveLimits archiveLimits,
            dev.forgex.core.packages.ports.PackageBlobStore packageBlobStore,
            dev.forgex.core.packages.ports.PackageInstallationPort packageInstallation,
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.packages.ports.TemplatePackageRepository templatePackageRepository,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock,
            dev.forgex.core.platform.ports.PlatformSettingRepository platformSettingRepository,
            dev.forgex.core.packages.PublisherKeyService publisherKeyService,
            ForgeXProperties properties) {
        return new dev.forgex.core.packages.PackageImportService(
                archiveInspector,
                manifestValidator,
                archiveLimits,
                packageBlobStore,
                packageInstallation,
                providerPackageRepository,
                templatePackageRepository,
                auditEventRepository,
                idGenerator,
                clock,
                publisherKeys(properties),
                publisherKeyService::publicKeyFor,
                () -> dev.forgex.core.packages.SigningPolicy.parse(platformSettingRepository.findAll()));
    }

    @Bean
    public dev.forgex.core.packages.OfflineCatalogService offlineCatalogService(
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.packages.ports.TemplatePackageRepository templatePackageRepository,
            dev.forgex.core.packages.ports.PackageBlobStore packageBlobStore,
            dev.forgex.core.packages.PackageImportService packageImportService) {
        return new dev.forgex.core.packages.OfflineCatalogService(
                providerPackageRepository, templatePackageRepository, packageBlobStore, packageImportService);
    }

    @Bean
    public dev.forgex.core.packages.PublisherKeyService publisherKeyService(
            dev.forgex.core.platform.ports.PlatformSettingRepository platformSettingRepository,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.packages.PublisherKeyService(
                platformSettingRepository, auditEventRepository, idGenerator, clock);
    }

    @Bean
    public dev.forgex.core.packages.PublisherProfileService publisherProfileService(
            dev.forgex.core.platform.ports.PlatformSettingRepository platformSettingRepository,
            dev.forgex.core.packages.PublisherKeyService publisherKeyService,
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.packages.ports.TemplatePackageRepository templatePackageRepository,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.packages.PublisherProfileService(
                platformSettingRepository,
                publisherKeyService,
                providerPackageRepository,
                templatePackageRepository,
                auditEventRepository,
                idGenerator,
                clock);
    }

    @Bean
    public dev.forgex.core.assistant.AiEndpointService aiEndpointService(
            dev.forgex.core.platform.ports.PlatformSettingRepository platformSettingRepository,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.assistant.AiEndpointService(
                platformSettingRepository, auditEventRepository, idGenerator, clock);
    }

    @Bean
    public dev.forgex.core.assistant.AiAssistantAdapter aiAssistantAdapter() {
        return new dev.forgex.core.assistant.AiAssistantAdapter();
    }

    @Bean
    public dev.forgex.core.assistant.AiAssistantService aiAssistantService(
            dev.forgex.core.assistant.AiEndpointService aiEndpointService,
            dev.forgex.core.assistant.AiAssistantAdapter aiAssistantAdapter,
            dev.forgex.core.catalog.ports.CompatibilityCatalogRepository compatibilityCatalogRepository,
            dev.forgex.core.catalog.ports.CapabilityDefinitionRepository capabilityDefinitionRepository,
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.resolver.Resolver resolver,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.assistant.AiAssistantService(
                aiEndpointService,
                aiAssistantAdapter,
                compatibilityCatalogRepository,
                capabilityDefinitionRepository,
                providerPackageRepository,
                resolver,
                auditEventRepository,
                idGenerator,
                clock);
    }

    @Bean
    public dev.forgex.core.packages.PrivateRegistryService privateRegistryService(
            dev.forgex.core.platform.ports.PlatformSettingRepository platformSettingRepository,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.packages.PrivateRegistryService(
                platformSettingRepository, auditEventRepository, idGenerator, clock);
    }

    @Bean
    public dev.forgex.core.packages.RegistryClient registryClient(
            dev.forgex.core.validator.ArchiveLimits archiveLimits) {
        return new dev.forgex.core.packages.RegistryClient(archiveLimits.maxArchiveBytes());
    }

    @Bean
    public dev.forgex.core.packages.PrivateRegistryImportService privateRegistryImportService(
            dev.forgex.core.packages.PrivateRegistryService privateRegistryService,
            dev.forgex.core.packages.RegistryClient registryClient,
            dev.forgex.core.packages.PackageImportService packageImportService,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.packages.PrivateRegistryImportService(
                privateRegistryService, registryClient, packageImportService, auditEventRepository, idGenerator, clock);
    }

    @Bean
    public dev.forgex.core.packages.RegistryServingService registryServingService(
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.packages.ports.TemplatePackageRepository templatePackageRepository,
            dev.forgex.core.packages.ports.PackageBlobStore packageBlobStore) {
        return new dev.forgex.core.packages.RegistryServingService(
                providerPackageRepository, templatePackageRepository, packageBlobStore);
    }

    @Bean
    public dev.forgex.core.packages.CommunityReviewService communityReviewService(
            dev.forgex.core.packages.ports.CommunityReviewRepository communityReviewRepository,
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.packages.ports.TemplatePackageRepository templatePackageRepository,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.packages.CommunityReviewService(
                communityReviewRepository,
                providerPackageRepository,
                templatePackageRepository,
                auditEventRepository,
                idGenerator,
                clock);
    }

    /**
     * Registered publisher public keys (Base64 X.509 SubjectPublicKeyInfo) keyed by publisher id,
     * for verifying declared package signatures (V1.1 groundwork; V2.1 enforces).
     */
    private static Map<String, String> publisherKeys(ForgeXProperties properties) {
        Map<String, String> keys = new java.util.LinkedHashMap<>();
        for (var publisher : properties.getPublishers()) {
            keys.put(publisher.getId(), publisher.getPublicKey());
        }
        return Map.copyOf(keys);
    }

    @Bean
    public dev.forgex.core.packages.ports.GitPackageFetcher gitPackageFetcher(ForgeXProperties properties) {
        var git = properties.getGit();
        return new dev.forgex.app.packages.GitCliPackageFetcher(
                git.getExecutable(), git.getTimeoutSeconds(), git.getMaxFiles(), git.getMaxTotalBytes());
    }

    @Bean
    public dev.forgex.core.packages.git.GitPackageImportService gitPackageImportService(
            dev.forgex.core.packages.ports.GitPackageFetcher gitPackageFetcher,
            dev.forgex.core.packages.PackageImportService packageImportService,
            ForgeXProperties properties) {
        // file:// repositories read local paths, so they are restricted to single-user local mode.
        boolean allowFileScheme = properties.getRuntime().getMode() == dev.forgex.core.platform.RuntimeMode.LOCAL;
        return new dev.forgex.core.packages.git.GitPackageImportService(
                gitPackageFetcher,
                packageImportService,
                new dev.forgex.core.packages.git.GitImportSettings(
                        properties.getGit().isEnabled(), allowFileScheme));
    }

    @Bean
    public dev.forgex.core.packages.PackageReviewService packageReviewService(
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.packages.ports.TemplatePackageRepository templatePackageRepository,
            dev.forgex.core.packages.PackageLifecycleService packageLifecycleService,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.packages.PackageReviewService(
                providerPackageRepository,
                templatePackageRepository,
                packageLifecycleService,
                auditEventRepository,
                idGenerator,
                clock);
    }

    @Bean
    public dev.forgex.core.packages.PackageLifecycleService packageLifecycleService(
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.packages.ports.TemplatePackageRepository templatePackageRepository,
            dev.forgex.core.packages.ports.PackageBlobStore packageBlobStore,
            dev.forgex.core.validator.ArchiveInspector archiveInspector,
            dev.forgex.core.validator.ManifestValidator manifestValidator,
            dev.forgex.core.validator.ArchiveLimits archiveLimits,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.packages.PackageLifecycleService(
                providerPackageRepository,
                templatePackageRepository,
                packageBlobStore,
                archiveInspector,
                manifestValidator,
                archiveLimits,
                auditEventRepository,
                idGenerator,
                clock);
    }

    @Bean
    public dev.forgex.core.audit.AuditRetentionService auditRetentionService(
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.core.platform.ports.PlatformSettingRepository platformSettingRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.audit.AuditRetentionService(
                auditEventRepository, platformSettingRepository, idGenerator, clock);
    }

    @Bean
    public dev.forgex.core.stacks.GoldenPathService goldenPathService(
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.packages.ports.TemplatePackageRepository templatePackageRepository,
            dev.forgex.core.catalog.ports.CapabilityDefinitionRepository capabilityDefinitionRepository,
            dev.forgex.core.platform.ports.PlatformSettingRepository platformSettingRepository,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.stacks.GoldenPathService(
                providerPackageRepository,
                templatePackageRepository,
                capabilityDefinitionRepository,
                platformSettingRepository,
                auditEventRepository,
                idGenerator,
                clock);
    }

    @Bean
    public dev.forgex.core.resolver.PolicyReportService policyReportService(
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.packages.ports.TemplatePackageRepository templatePackageRepository,
            dev.forgex.core.catalog.ports.CompatibilityCatalogRepository compatibilityCatalogRepository,
            dev.forgex.core.platform.ports.PlatformSettingRepository platformSettingRepository,
            java.time.Clock clock) {
        return new dev.forgex.core.resolver.PolicyReportService(
                providerPackageRepository,
                templatePackageRepository,
                compatibilityCatalogRepository,
                platformSettingRepository,
                clock);
    }

    @Bean
    public dev.forgex.core.packages.PackageCatalogService packageCatalogService(
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.packages.ports.TemplatePackageRepository templatePackageRepository,
            dev.forgex.core.platform.ports.PlatformSettingRepository platformSettingRepository) {
        return new dev.forgex.core.packages.PackageCatalogService(
                providerPackageRepository,
                templatePackageRepository,
                () -> dev.forgex.core.packages.CuratedPackages.parse(platformSettingRepository.findAll()));
    }

    @Bean
    public dev.forgex.core.packages.PackageSubmissionService packageSubmissionService(
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.packages.ports.TemplatePackageRepository templatePackageRepository,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.packages.PackageSubmissionService(
                providerPackageRepository, templatePackageRepository, auditEventRepository, idGenerator, clock);
    }

    @Bean
    public dev.forgex.core.packages.PackageSchemaService packageSchemaService(
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.packages.ports.TemplatePackageRepository templatePackageRepository,
            dev.forgex.core.packages.ports.PackageBlobStore packageBlobStore) {
        return new dev.forgex.core.packages.PackageSchemaService(
                providerPackageRepository, templatePackageRepository, packageBlobStore);
    }

    @Bean
    public dev.forgex.core.profile.ProjectProfileService projectProfileService(
            dev.forgex.core.profile.ports.ProjectProfileRepository projectProfileRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.profile.ProjectProfileService(projectProfileRepository, idGenerator, clock);
    }

    @Bean
    public dev.forgex.app.packages.BuiltinPackageSeeder builtinPackageSeeder(
            dev.forgex.core.packages.PackageImportService packageImportService,
            dev.forgex.repository.migration.MigrationResult migrations,
            dev.forgex.storage.StorageLayout storageLayout) {
        dev.forgex.app.packages.BuiltinPackageSeeder seeder =
                new dev.forgex.app.packages.BuiltinPackageSeeder(packageImportService);
        seeder.seed();
        return seeder;
    }

    @Bean
    public dev.forgex.app.catalog.CatalogSeeder catalogSeeder(
            dev.forgex.core.catalog.ports.CapabilityDefinitionRepository capabilityDefinitionRepository,
            dev.forgex.core.catalog.ports.CompatibilityCatalogRepository compatibilityCatalogRepository,
            dev.forgex.repository.migration.MigrationResult migrations) {
        dev.forgex.app.catalog.CatalogSeeder seeder = new dev.forgex.app.catalog.CatalogSeeder(
                capabilityDefinitionRepository, compatibilityCatalogRepository);
        seeder.seed();
        return seeder;
    }

    @Bean
    public dev.forgex.core.resolver.Resolver resolver(
            dev.forgex.core.packages.ports.TemplatePackageRepository templatePackageRepository,
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.catalog.ports.CapabilityDefinitionRepository capabilityDefinitionRepository,
            dev.forgex.core.catalog.ports.CompatibilityCatalogRepository compatibilityCatalogRepository,
            dev.forgex.core.platform.ports.PlatformSettingRepository platformSettingRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock,
            ForgeXProperties properties) {
        return new dev.forgex.core.resolver.Resolver(
                templatePackageRepository,
                providerPackageRepository,
                capabilityDefinitionRepository,
                compatibilityCatalogRepository,
                idGenerator,
                clock,
                properties.getPlatform().getGeneratorVersion(),
                () -> platformSettingRepository.findAll(),
                () -> dev.forgex.core.resolver.PackagePolicy.parse(platformSettingRepository.findAll()),
                () -> dev.forgex.core.resolver.CompatibilityMatrix.parse(platformSettingRepository.findAll()),
                () -> dev.forgex.core.resolver.DependencyMirrors.parse(platformSettingRepository.findAll()),
                () -> dev.forgex.core.resolver.OrganizationTemplate.parse(platformSettingRepository.findAll()));
    }

    @Bean
    public dev.forgex.core.generation.GenerationJobService generationJobService(
            dev.forgex.core.generation.ports.GenerationJobRepository generationJobRepository,
            dev.forgex.core.generation.ports.PlanSnapshotRepository planSnapshotRepository,
            dev.forgex.core.generation.ports.GeneratedArtifactRepository generatedArtifactRepository,
            dev.forgex.storage.FileSystemGeneratedArtifactStore generatedArtifactStore,
            dev.forgex.core.resolver.Resolver resolver,
            dev.forgex.core.generator.Generator generator,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock,
            ForgeXProperties properties) {
        return new dev.forgex.core.generation.GenerationJobService(
                generationJobRepository,
                planSnapshotRepository,
                generatedArtifactRepository,
                generatedArtifactStore,
                resolver,
                generator,
                auditEventRepository,
                idGenerator,
                clock,
                properties.getArtifacts().getRetentionDays(),
                false,
                properties.getPlatform().getGeneratorVersion());
    }

    @Bean
    public dev.forgex.core.users.UserService userService(
            dev.forgex.core.users.ports.UserRepository userRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.users.UserService(userRepository, idGenerator, clock);
    }

    @Bean
    public dev.forgex.api.security.oidc.OidcTokenVerifier oidcTokenVerifier(java.time.Clock clock) {
        return new dev.forgex.api.security.oidc.OidcTokenVerifier(clock);
    }

    @Bean
    public dev.forgex.api.security.oidc.OidcService oidcService(
            dev.forgex.core.platform.ports.PlatformSettingRepository platformSettingRepository,
            dev.forgex.core.users.UserService userService,
            dev.forgex.api.security.SessionStore sessionStore,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock,
            dev.forgex.api.security.oidc.OidcTokenVerifier oidcTokenVerifier,
            dev.forgex.api.config.ForgeXSecurityProperties securityProperties) {
        return new dev.forgex.api.security.oidc.OidcService(
                platformSettingRepository,
                userService,
                sessionStore,
                auditEventRepository,
                idGenerator,
                clock,
                oidcTokenVerifier,
                dev.forgex.api.security.oidc.OidcService.defaultTokenExchanger(),
                securityProperties);
    }

    @Bean
    public dev.forgex.core.generation.DirectoryWriteService directoryWriteService(
            dev.forgex.core.generation.GenerationJobService generationJobService,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.generation.DirectoryWriteService(
                generationJobService, auditEventRepository, idGenerator, clock);
    }

    @Bean
    public dev.forgex.core.generation.UpgradeService upgradeService(
            dev.forgex.core.generation.GenerationJobService generationJobService,
            dev.forgex.core.generation.ports.PlanSnapshotRepository planSnapshotRepository,
            dev.forgex.core.resolver.Resolver resolver,
            dev.forgex.core.generator.Generator generator,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        return new dev.forgex.core.generation.UpgradeService(
                generationJobService,
                planSnapshotRepository,
                resolver,
                generator,
                auditEventRepository,
                idGenerator,
                clock,
                false);
    }

    @Bean
    public dev.forgex.core.generation.DriftService driftService(
            dev.forgex.core.generation.GenerationJobService generationJobService,
            dev.forgex.core.generation.ports.PlanSnapshotRepository planSnapshotRepository) {
        return new dev.forgex.core.generation.DriftService(generationJobService, planSnapshotRepository);
    }

    @Bean
    public dev.forgex.storage.FileSystemGeneratedArtifactStore generatedArtifactStore(
            dev.forgex.storage.StorageLayout storageLayout, dev.forgex.common.id.IdGenerator idGenerator) {
        return new dev.forgex.storage.FileSystemGeneratedArtifactStore(storageLayout, idGenerator);
    }

    @Bean
    public dev.forgex.api.ratelimit.RateLimitFilter rateLimitFilter(
            ForgeXProperties properties, dev.forgex.api.config.ForgeXSecurityProperties securityProperties) {
        return new dev.forgex.api.ratelimit.RateLimitFilter(
                properties.getRateLimit().getImportsPerHour(),
                properties.getRateLimit().getGenerationsPerHour(),
                securityProperties.getLoginAttemptsPerMinute());
    }

    @Bean
    public org.springframework.boot.web.servlet.FilterRegistrationBean<dev.forgex.api.ratelimit.RateLimitFilter>
            rateLimitFilterRegistration(dev.forgex.api.ratelimit.RateLimitFilter rateLimitFilter) {
        org.springframework.boot.web.servlet.FilterRegistrationBean<dev.forgex.api.ratelimit.RateLimitFilter>
                registration = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(rateLimitFilter);
        registration.addUrlPatterns(
                "/api/v1/packages/providers/import", "/api/v1/packages/templates/import", "/api/v1/generations");
        registration.setOrder(20);
        return registration;
    }

    private static java.util.List<String> replaceFirst(java.util.List<String> command, String executable) {
        if (command.isEmpty()) {
            return java.util.List.of(executable);
        }
        java.util.List<String> replaced = new java.util.ArrayList<>(command);
        replaced.set(0, executable);
        return replaced;
    }

    @Bean
    public dev.forgex.core.build.ports.BuildVerifier buildVerifier() {
        return new dev.forgex.app.build.LocalProcessBuildVerifier();
    }

    @Bean
    public dev.forgex.storage.FileSystemBuildLogStore buildLogStore(
            dev.forgex.storage.StorageLayout storageLayout, dev.forgex.common.id.IdGenerator idGenerator) {
        return new dev.forgex.storage.FileSystemBuildLogStore(storageLayout, idGenerator);
    }

    @Bean
    public dev.forgex.core.build.BuildVerificationService buildVerificationService(
            dev.forgex.core.generation.ports.GenerationJobRepository generationJobRepository,
            dev.forgex.core.generation.ports.GeneratedArtifactRepository generatedArtifactRepository,
            dev.forgex.core.build.ports.BuildVerificationRepository buildVerificationRepository,
            dev.forgex.core.build.ports.BuildVerifier buildVerifier,
            dev.forgex.storage.FileSystemBuildLogStore buildLogStore,
            dev.forgex.core.audit.AuditEventRepository auditEventRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock,
            ForgeXProperties properties) {
        var verification = properties.getBuild().getVerification();
        boolean serverMode = properties.getRuntime().getMode() == dev.forgex.core.platform.RuntimeMode.SERVER;
        var policy = new dev.forgex.core.build.BuildVerificationPolicy(
                verification.isEnabled(),
                serverMode,
                serverMode ? "sandbox-worker" : "subprocess",
                verification.getMaven() == null
                        ? verification.getCommand()
                        : replaceFirst(verification.getCommand(), verification.getMaven()),
                verification.getTimeoutSeconds(),
                verification.getMaxLogBytes(),
                verification.isOffline(),
                properties.getBuild().getVerification().getMavenSettings());
        return new dev.forgex.core.build.BuildVerificationService(
                generationJobRepository,
                generatedArtifactRepository,
                buildVerificationRepository,
                buildVerifier,
                buildLogStore,
                auditEventRepository,
                idGenerator,
                clock,
                policy);
    }

    @Bean
    public dev.forgex.core.generator.Generator generator(
            dev.forgex.core.packages.ports.TemplatePackageRepository templatePackageRepository,
            dev.forgex.core.packages.ports.ProviderPackageRepository providerPackageRepository,
            dev.forgex.core.packages.ports.PackageBlobStore packageBlobStore,
            dev.forgex.core.validator.ArchiveInspector archiveInspector,
            dev.forgex.core.validator.ArchiveLimits archiveLimits,
            ForgeXProperties properties) {
        return new dev.forgex.core.generator.Generator(
                templatePackageRepository,
                providerPackageRepository,
                packageBlobStore,
                archiveInspector,
                archiveLimits,
                dev.forgex.core.generator.GenerationLimits.defaults(),
                new dev.forgex.core.generator.FreeMarkerRenderer(),
                properties.getPlatform().getGeneratorVersion());
    }
}
