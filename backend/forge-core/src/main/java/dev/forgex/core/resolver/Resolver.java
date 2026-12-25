package dev.forgex.core.resolver;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.hash.Sha256;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.catalog.CapabilityDefinition;
import dev.forgex.core.catalog.CompatibilityCatalog;
import dev.forgex.core.catalog.ports.CapabilityDefinitionRepository;
import dev.forgex.core.catalog.ports.CompatibilityCatalogRepository;
import dev.forgex.core.packages.CanonicalJson;
import dev.forgex.core.packages.InstalledPackageRecord;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.LifecycleStatus;
import dev.forgex.core.packages.ProviderPackageRecord;
import dev.forgex.core.packages.SemVer;
import dev.forgex.core.packages.TemplatePackageRecord;
import dev.forgex.core.packages.ValidationStatus;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.resolver.ProjectSpec.CapabilitySelection;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * The deterministic V1 resolver: turns a normalized {@link ProjectSpec} plus enabled package
 * versions, capability definitions and the active compatibility catalog into structured
 * diagnostics or an immutable generation plan. No network access, no package code execution, no
 * silent version choice.
 */
public class Resolver {

    private final TemplatePackageRepository templateRepository;
    private final ProviderPackageRepository providerRepository;
    private final CapabilityDefinitionRepository capabilityRepository;
    private final CompatibilityCatalogRepository compatibilityRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;
    private final String generatorVersion;
    /** Organization-level compatibility baseline overrides (V2.0); empty unless configured. */
    private final java.util.function.Supplier<Map<String, String>> catalogOverrides;
    /** Organization package policy: the packages (and ranges) resolutions may use (V2.0). */
    private final java.util.function.Supplier<PackagePolicy> packagePolicy;
    /** Organization-level compatibility matrix (V2.1): Java/build bounds and dependency ranges. */
    private final java.util.function.Supplier<CompatibilityMatrix> compatibilityMatrix;
    /** Organization dependency mirrors (V2.1): private Maven/Gradle repositories frozen into plans. */
    private final java.util.function.Supplier<DependencyMirrors> dependencyMirrors;
    /** Custom organization template files (V2.1) added to every generated project. */
    private final java.util.function.Supplier<OrganizationTemplate> organizationTemplate;

    public Resolver(
            TemplatePackageRepository templateRepository,
            ProviderPackageRepository providerRepository,
            CapabilityDefinitionRepository capabilityRepository,
            CompatibilityCatalogRepository compatibilityRepository,
            IdGenerator idGenerator,
            Clock clock,
            String generatorVersion) {
        this(
                templateRepository,
                providerRepository,
                capabilityRepository,
                compatibilityRepository,
                idGenerator,
                clock,
                generatorVersion,
                Map::of);
    }

    public Resolver(
            TemplatePackageRepository templateRepository,
            ProviderPackageRepository providerRepository,
            CapabilityDefinitionRepository capabilityRepository,
            CompatibilityCatalogRepository compatibilityRepository,
            IdGenerator idGenerator,
            Clock clock,
            String generatorVersion,
            java.util.function.Supplier<Map<String, String>> catalogOverrides) {
        this(
                templateRepository,
                providerRepository,
                capabilityRepository,
                compatibilityRepository,
                idGenerator,
                clock,
                generatorVersion,
                catalogOverrides,
                PackagePolicy::disabled);
    }

    public Resolver(
            TemplatePackageRepository templateRepository,
            ProviderPackageRepository providerRepository,
            CapabilityDefinitionRepository capabilityRepository,
            CompatibilityCatalogRepository compatibilityRepository,
            IdGenerator idGenerator,
            Clock clock,
            String generatorVersion,
            java.util.function.Supplier<Map<String, String>> catalogOverrides,
            java.util.function.Supplier<PackagePolicy> packagePolicy) {
        this(
                templateRepository,
                providerRepository,
                capabilityRepository,
                compatibilityRepository,
                idGenerator,
                clock,
                generatorVersion,
                catalogOverrides,
                packagePolicy,
                CompatibilityMatrix::disabled);
    }

    public Resolver(
            TemplatePackageRepository templateRepository,
            ProviderPackageRepository providerRepository,
            CapabilityDefinitionRepository capabilityRepository,
            CompatibilityCatalogRepository compatibilityRepository,
            IdGenerator idGenerator,
            Clock clock,
            String generatorVersion,
            java.util.function.Supplier<Map<String, String>> catalogOverrides,
            java.util.function.Supplier<PackagePolicy> packagePolicy,
            java.util.function.Supplier<CompatibilityMatrix> compatibilityMatrix) {
        this(
                templateRepository,
                providerRepository,
                capabilityRepository,
                compatibilityRepository,
                idGenerator,
                clock,
                generatorVersion,
                catalogOverrides,
                packagePolicy,
                compatibilityMatrix,
                DependencyMirrors::disabled);
    }

    public Resolver(
            TemplatePackageRepository templateRepository,
            ProviderPackageRepository providerRepository,
            CapabilityDefinitionRepository capabilityRepository,
            CompatibilityCatalogRepository compatibilityRepository,
            IdGenerator idGenerator,
            Clock clock,
            String generatorVersion,
            java.util.function.Supplier<Map<String, String>> catalogOverrides,
            java.util.function.Supplier<PackagePolicy> packagePolicy,
            java.util.function.Supplier<CompatibilityMatrix> compatibilityMatrix,
            java.util.function.Supplier<DependencyMirrors> dependencyMirrors) {
        this(
                templateRepository,
                providerRepository,
                capabilityRepository,
                compatibilityRepository,
                idGenerator,
                clock,
                generatorVersion,
                catalogOverrides,
                packagePolicy,
                compatibilityMatrix,
                dependencyMirrors,
                OrganizationTemplate::disabled);
    }

    public Resolver(
            TemplatePackageRepository templateRepository,
            ProviderPackageRepository providerRepository,
            CapabilityDefinitionRepository capabilityRepository,
            CompatibilityCatalogRepository compatibilityRepository,
            IdGenerator idGenerator,
            Clock clock,
            String generatorVersion,
            java.util.function.Supplier<Map<String, String>> catalogOverrides,
            java.util.function.Supplier<PackagePolicy> packagePolicy,
            java.util.function.Supplier<CompatibilityMatrix> compatibilityMatrix,
            java.util.function.Supplier<DependencyMirrors> dependencyMirrors,
            java.util.function.Supplier<OrganizationTemplate> organizationTemplate) {
        this.templateRepository = templateRepository;
        this.providerRepository = providerRepository;
        this.capabilityRepository = capabilityRepository;
        this.compatibilityRepository = compatibilityRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
        this.generatorVersion = generatorVersion;
        this.catalogOverrides = catalogOverrides == null ? Map::of : catalogOverrides;
        this.packagePolicy = packagePolicy == null ? PackagePolicy::disabled : packagePolicy;
        this.compatibilityMatrix = compatibilityMatrix == null ? CompatibilityMatrix::disabled : compatibilityMatrix;
        this.dependencyMirrors = dependencyMirrors == null ? DependencyMirrors::disabled : dependencyMirrors;
        this.organizationTemplate =
                organizationTemplate == null ? OrganizationTemplate::disabled : organizationTemplate;
    }

    /** Outcome of one resolution run. {@code plan} is present only when nothing is blocked. */
    public record ResolutionOutcome(
            String status,
            TemplatePackageRecord template,
            List<PlanDiagnostic> diagnostics,
            JsonNode plan,
            List<PlanDependency> dependencies,
            int fileCount) {

        public boolean isBlocked() {
            return "blocked".equals(status);
        }
    }

    /** One resolved dependency with provenance. */
    public record PlanDependency(
            String groupId,
            String artifactId,
            String version,
            String scope,
            boolean optional,
            String classifier,
            String type,
            String catalogKey,
            List<Exclusion> exclusions,
            List<Owner> requestedBy) {

        public record Owner(String type, String id, String version) {}

        public record Exclusion(String groupId, String artifactId) {}
    }

    private static final class SelectedProvider {
        final InstalledPackageRecord record;
        final CapabilitySelection selection;
        final JsonNode manifest;
        final List<String> features = new ArrayList<>();

        SelectedProvider(InstalledPackageRecord record, CapabilitySelection selection, JsonNode manifest) {
            this.record = record;
            this.selection = selection;
            this.manifest = manifest;
            manifest.path("capabilities")
                    .forEach(capability ->
                            capability.path("features").forEach(feature -> features.add(feature.asText())));
        }

        InstalledPackageRecord record() {
            return record;
        }

        CapabilitySelection selection() {
            return selection;
        }

        boolean declaresCapability(String capabilityId) {
            return capabilityImplementations(capabilityId).size() > 0;
        }

        List<JsonNode> capabilityImplementations(String capabilityId) {
            List<JsonNode> matches = new ArrayList<>();
            manifest.path("capabilities").forEach(node -> {
                if (capabilityId.equals(node.path("id").asText())) {
                    matches.add(node);
                }
            });
            return matches;
        }
    }

    private static final class CapabilityResolution {
        final Map<String, SelectedProvider> selected = new LinkedHashMap<>();
        final Map<String, String> satisfiedPrimary = new LinkedHashMap<>();
        final Map<String, String> satisfiedSupporting = new LinkedHashMap<>();
    }

    private static final class DependencyResolution {
        final Map<String, PlanDependency> byCoordinates = new LinkedHashMap<>();
        final List<PlanDependency> resolved = new ArrayList<>();
    }

    private static final class OutputPlan {
        final List<PlanOutput> outputs = new ArrayList<>();
        final Set<String> createdPaths = new HashSet<>();
        final Map<String, Integer> contributionCounts = new TreeMap<>();
    }

    private record PlanOutput(
            String path, String strategy, String slot, String ownerType, String ownerId, String ownerVersion) {}

    public ResolutionOutcome resolve(ProjectSpec spec, boolean allowUncatalogedVersions) {
        List<PlanDiagnostic> diagnostics = new ArrayList<>();
        CompatibilityCatalog catalog = activeCatalog();

        Optional<TemplatePackageRecord> template =
                resolveTemplate(spec.templateId(), spec.templateVersionRange(), diagnostics);
        if (template.isEmpty()) {
            return new ResolutionOutcome("blocked", null, PlanDiagnostic.sorted(diagnostics), null, List.of(), 0);
        }
        TemplatePackageRecord templateRecord = template.get();
        JsonNode templateManifest = Json.parseJson(templateRecord.manifestJson());
        List<PlanDiagnostic.RelatedSelection> templateRef =
                List.of(PlanDiagnostic.RelatedSelection.template(templateRecord.packageId()));

        // Limited single-level inheritance: resolve the declared parent (installed, enabled,
        // digest-matching) and layer the child manifest on top of it. The parent must not extend
        // another template, keeping merge order explicit and the plan reproducible.
        TemplatePackageRecord parentRecord = null;
        TemplateInheritance.ExtendsRef extendsRef = TemplateInheritance.declaredParent(templateManifest);
        if (extendsRef != null) {
            Optional<TemplatePackageRecord> parent =
                    resolveTemplate(extendsRef.id(), extendsRef.versionRange(), diagnostics);
            if (parent.isEmpty()) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "TEMPLATE_PARENT_MISSING",
                        "Template '" + templateRecord.packageId() + "' extends '" + extendsRef.id()
                                + "' which is not installed or not enabled.",
                        "Install and enable the parent template, or remove the extends declaration.",
                        null,
                        templateRef));
            } else {
                parentRecord = parent.get();
                JsonNode parentManifest = Json.parseJson(parentRecord.manifestJson());
                if (TemplateInheritance.declaredParent(parentManifest) != null) {
                    diagnostics.add(PlanDiagnostic.blocked(
                            "TEMPLATE_INHERITANCE_TOO_DEEP",
                            "Parent template '" + parentRecord.packageId()
                                    + "' also extends another template; only single-level inheritance is supported.",
                            "Flatten the parent template.",
                            null,
                            templateRef));
                } else {
                    templateManifest = TemplateInheritance.effectiveManifest(templateManifest, parentManifest);
                }
            }
        }

        checkBuildSystemAndJava(
                spec, templateManifest, templateRecord.projectKind(), catalog, diagnostics, templateRef);

        CapabilityResolution capabilities = resolveCapabilities(spec, templateRecord, templateManifest, diagnostics);
        Map<String, SelectedProvider> selected = capabilities.selected;

        collectDeclaredConflicts(selected, capabilities, diagnostics);

        DependencyResolution dependencies = resolveDependencies(
                templateRecord, templateManifest, selected, catalog, allowUncatalogedVersions, diagnostics);
        OutputPlan outputs = resolveOutputs(spec, templateRecord, templateManifest, selected, diagnostics);
        checkOrganizationTemplateCollisions(outputs, diagnostics);

        catalog.projectFamily(templateRecord.projectKind())
                .ifPresentOrElse(
                        family -> {
                            if (family.isBlocked()) {
                                diagnostics.add(PlanDiagnostic.blocked(
                                        "TEMPLATE_FAMILY_BLOCKED",
                                        "Project family '" + family.id() + "' is blocked in compatibility catalog "
                                                + catalog.catalogVersion() + ".",
                                        "Choose a different project kind or update the catalog.",
                                        null,
                                        templateRef));
                            } else if (!family.isVerified()) {
                                diagnostics.add(PlanDiagnostic.warning(
                                        "COMPATIBILITY_UNVERIFIED",
                                        "Project family '" + family.id() + "' is declared but not build-verified.",
                                        "Generated projects may need manual repair until the family is verified.",
                                        "Run the family acceptance build and record it in the compatibility catalog.",
                                        templateRef));
                            }
                        },
                        () -> diagnostics.add(PlanDiagnostic.warning(
                                "COMPATIBILITY_UNVERIFIED",
                                "Project family '" + templateRecord.projectKind()
                                        + "' has no compatibility catalog entry.",
                                "The combination is generated from pinned versions but has no recorded evidence.",
                                "Add the family to the compatibility catalog and record verification evidence.",
                                templateRef)));

        validateScaffolding(spec, diagnostics);

        List<PlanDiagnostic> sorted = PlanDiagnostic.sorted(diagnostics);
        boolean blocked = sorted.stream().anyMatch(d -> d.severity() == PlanDiagnostic.Severity.BLOCKED);
        String status = blocked
                ? "blocked"
                : sorted.stream().anyMatch(d -> d.severity() == PlanDiagnostic.Severity.WARNING) ? "warning" : "valid";

        if (blocked) {
            return new ResolutionOutcome(
                    "blocked", templateRecord, sorted, null, dependencies.resolved, outputs.outputs.size());
        }

        JsonNode plan = buildPlan(
                spec,
                templateRecord,
                parentRecord,
                templateManifest,
                capabilities,
                selected,
                dependencies,
                outputs,
                sorted,
                catalog);
        return new ResolutionOutcome(
                status, templateRecord, sorted, plan, dependencies.resolved, outputs.outputs.size());
    }

    /** CRUD scaffolding metadata must name each table once and carry exactly one primary key. */
    private static void validateScaffolding(ProjectSpec spec, List<PlanDiagnostic> diagnostics) {
        Set<String> tableNames = new HashSet<>();
        for (ProjectSpec.ScaffoldTable table : spec.scaffolding()) {
            if (!tableNames.add(table.name())) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "SCAFFOLD_DUPLICATE_TABLE",
                        "Scaffolding declares table '" + table.name() + "' twice.",
                        "Declare each table once."));
            }
            long primaryKeys = table.columns().stream()
                    .filter(ProjectSpec.ScaffoldColumn::primaryKey)
                    .count();
            if (primaryKeys == 0) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "SCAFFOLD_PRIMARY_KEY_MISSING",
                        "Scaffolding table '" + table.name() + "' has no primary key column.",
                        "Mark exactly one column with primaryKey: true."));
            } else if (primaryKeys > 1) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "SCAFFOLD_PRIMARY_KEY_MULTIPLE",
                        "Scaffolding table '" + table.name() + "' has " + primaryKeys + " primary key columns.",
                        "Mark exactly one column with primaryKey: true."));
            }
            Set<String> columnNames = new HashSet<>();
            for (ProjectSpec.ScaffoldColumn column : table.columns()) {
                if (!columnNames.add(column.name())) {
                    diagnostics.add(PlanDiagnostic.blocked(
                            "SCAFFOLD_DUPLICATE_COLUMN",
                            "Scaffolding table '" + table.name() + "' declares column '" + column.name() + "' twice.",
                            "Declare each column once."));
                }
            }
        }
    }

    /** product_category → ProductCategory; productId → ProductId. */
    private static String pascalCase(String name) {
        var builder = new StringBuilder();
        boolean upper = true;
        for (char character : name.toCharArray()) {
            if (!Character.isLetterOrDigit(character)) {
                upper = true;
                continue;
            }
            builder.append(upper ? Character.toUpperCase(character) : character);
            upper = false;
        }
        return builder.toString();
    }

    /** created_at → createdAt; productId → productId. */
    private static String camelCase(String name) {
        String pascal = pascalCase(name);
        return pascal.isEmpty() ? pascal : Character.toLowerCase(pascal.charAt(0)) + pascal.substring(1);
    }

    /**
     * Legacy default scaffolding type mapping (V1.2 behaviour): used when the project family
     * declares no {@code scaffoldingTypes} block (V3.2, ADR-046). The official Java families
     * declare exactly this table in the catalog, keeping Java plans byte-identical.
     */
    private static final CompatibilityCatalog.ScaffoldingTypes DEFAULT_SCAFFOLDING_TYPES =
            new CompatibilityCatalog.ScaffoldingTypes(
                    "java",
                    Map.ofEntries(
                            Map.entry("string", "String"),
                            Map.entry("int", "Integer"),
                            Map.entry("long", "Long"),
                            Map.entry("decimal", "java.math.BigDecimal"),
                            Map.entry("boolean", "Boolean"),
                            Map.entry("date", "java.time.LocalDate"),
                            Map.entry("timestamp", "java.time.LocalDateTime"),
                            Map.entry("uuid", "java.util.UUID")),
                    Map.ofEntries(
                            Map.entry("string", "VARCHAR({length})"),
                            Map.entry("int", "INTEGER"),
                            Map.entry("long", "BIGINT"),
                            Map.entry("decimal", "DECIMAL(19,4)"),
                            Map.entry("boolean", "BOOLEAN"),
                            Map.entry("date", "DATE"),
                            Map.entry("timestamp", "TIMESTAMP"),
                            Map.entry("uuid", "VARCHAR(36)")));

    /** The family's declared scaffolding mapping, falling back to the legacy Java default. */
    private static CompatibilityCatalog.ScaffoldingTypes scaffoldingTypesFor(
            CompatibilityCatalog catalog, String projectKind) {
        return catalog.projectFamily(projectKind)
                .map(CompatibilityCatalog.ProjectFamily::scaffoldingTypes)
                .filter(types -> types != null && !types.types().isEmpty())
                .orElse(DEFAULT_SCAFFOLDING_TYPES);
    }

    /** Logical scaffolding type → language type used by the rendered entity fields. */
    private static String languageTypeFor(String type, CompatibilityCatalog.ScaffoldingTypes types) {
        return types.types().getOrDefault(type, types.types().getOrDefault("string", "String"));
    }

    /** Logical scaffolding type → SQL column type used by generated migrations. */
    private static String sqlTypeFor(ProjectSpec.ScaffoldColumn column, CompatibilityCatalog.ScaffoldingTypes types) {
        String template = types.sqlTypes().getOrDefault(column.type(), "VARCHAR({length})");
        return template.replace("{length}", String.valueOf(column.length() != null ? column.length() : 255));
    }

    // ------------------------------------------------------------------ template resolution

    private Optional<TemplatePackageRecord> resolveTemplate(
            String packageId, String versionRange, List<PlanDiagnostic> diagnostics) {
        List<TemplatePackageRecord> versions = templateRepository.listVersions(packageId).stream()
                .filter(record -> record.lifecycleStatus() == LifecycleStatus.ENABLED)
                .filter(record -> record.validationStatus() == ValidationStatus.VALID)
                .filter(record -> record.visibility() == dev.forgex.core.packages.PackageVisibility.SHARED)
                .toList();
        if (versions.isEmpty()) {
            diagnostics.add(PlanDiagnostic.blocked(
                    "TEMPLATE_NOT_FOUND",
                    "No enabled template '" + packageId + "' is installed.",
                    "Install and enable the template package first."));
            return Optional.empty();
        }
        VersionRange range;
        try {
            range = VersionRange.parse(versionRange);
        } catch (IllegalArgumentException e) {
            diagnostics.add(PlanDiagnostic.blocked(
                    "TEMPLATE_VERSION_UNAVAILABLE",
                    "Invalid template version range: " + versionRange,
                    "Use the documented range grammar (exact, x-wildcard, ^, ~, comparator set)."));
            return Optional.empty();
        }
        List<TemplatePackageRecord> matching = versions.stream()
                .filter(record -> range.matches(record.version()))
                .toList();
        if (matching.isEmpty()) {
            List<String> available = versions.stream()
                    .map(InstalledPackageRecord::version)
                    .sorted()
                    .toList();
            diagnostics.add(PlanDiagnostic.blocked(
                    "TEMPLATE_VERSION_UNAVAILABLE",
                    "Template '" + packageId + "' has no enabled version matching " + versionRange + "; available: "
                            + available + ".",
                    null,
                    "Publish a matching version or widen the range.",
                    List.of()));
            return Optional.empty();
        }
        Optional<TemplatePackageRecord> chosen =
                matching.stream().max(Comparator.comparing(record -> SemVer.parse(record.version())));
        TemplatePackageRecord selectedTemplate = chosen.orElseThrow();
        PackagePolicy policy = packagePolicy.get();
        PackagePolicy.Decision policyDecision = policy.checkTemplate(packageId, selectedTemplate.version());
        if (!policyDecision.approved()) {
            diagnostics.add(PlanDiagnostic.blocked(
                    policyDecision.code(),
                    policyDecision.reason(),
                    null,
                    "Ask an administrator to approve this package in the organization package policy.",
                    List.of(PlanDiagnostic.RelatedSelection.template(packageId))));
            return Optional.empty();
        }
        PackagePolicy.Decision licenseDecision = policy.checkLicense(selectedTemplate.license(), "Template", packageId);
        if (!licenseDecision.approved()) {
            diagnostics.add(PlanDiagnostic.blocked(
                    licenseDecision.code(),
                    licenseDecision.reason(),
                    null,
                    "Choose a template with an allowed license or ask an administrator to extend the policy.",
                    List.of(PlanDiagnostic.RelatedSelection.template(packageId))));
            return Optional.empty();
        }
        addDeprecationWarning(
                selectedTemplate, "Template", PlanDiagnostic.RelatedSelection.template(packageId), diagnostics);
        if (matching.size() > 1) {
            diagnostics.add(PlanDiagnostic.info(
                    "TEMPLATE_VERSION_SELECTED",
                    "Range " + versionRange + " resolved to "
                            + chosen.orElseThrow().version() + " (" + matching.size() + " candidates).",
                    PlanDiagnostic.RelatedSelection.template(packageId)));
        }
        return chosen;
    }

    private void checkBuildSystemAndJava(
            ProjectSpec spec,
            JsonNode templateManifest,
            String templateProjectKind,
            CompatibilityCatalog catalog,
            List<PlanDiagnostic> diagnostics,
            List<PlanDiagnostic.RelatedSelection> templateRef) {
        CompatibilityMatrix matrix = compatibilityMatrix.get();
        if (!matrix.javaAllowed(spec.javaVersion())) {
            diagnostics.add(PlanDiagnostic.blocked(
                    CompatibilityMatrix.ORG_JAVA_NOT_ALLOWED,
                    "Java " + spec.javaVersion() + " is not allowed by the organization compatibility matrix.",
                    null,
                    "Choose an allowed Java version: " + matrix.allowedJava() + ".",
                    templateRef));
        }
        if (!matrix.buildSystemAllowed(spec.buildSystem())) {
            diagnostics.add(PlanDiagnostic.blocked(
                    CompatibilityMatrix.ORG_BUILD_SYSTEM_NOT_ALLOWED,
                    "Build system '" + spec.buildSystem()
                            + "' is not allowed by the organization compatibility matrix.",
                    null,
                    "Choose an allowed build system: " + matrix.allowedBuildSystems() + ".",
                    templateRef));
        }
        if (matrix.familyBlocked(templateProjectKind)) {
            diagnostics.add(PlanDiagnostic.blocked(
                    CompatibilityMatrix.ORG_PROJECT_FAMILY_NOT_ALLOWED,
                    "Project family '" + templateProjectKind + "' is blocked by the organization compatibility matrix.",
                    "The organization restricted which project families may be generated.",
                    "Choose an allowed project family or ask an administrator to update the matrix.",
                    templateRef));
        }
        if ("gradle".equals(spec.buildSystem())) {
            // ADR-010: Gradle is allowed only for combinations the compatibility catalog records
            // (a non-blocked Gradle family); every other Gradle request stays blocked.
            if (!catalogHasBuildSystemFamily(catalog, "gradle")) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "GRADLE_UNSUPPORTED",
                        "Gradle is declared but no Gradle combination is recorded in the compatibility catalog.",
                        null,
                        "Use a recorded Gradle template family, or select the Maven build system (ADR-010).",
                        templateRef));
            }
        } else if ("npm".equals(spec.buildSystem())) {
            // V3.0 (ADR-044): non-Maven ecosystems require a recorded, non-blocked family.
            if (!catalogHasBuildSystemFamily(catalog, "npm")) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "NPM_UNSUPPORTED",
                        "npm is declared but no npm combination is recorded in the compatibility catalog.",
                        null,
                        "Use a recorded npm template family, or select Maven/Gradle.",
                        templateRef));
            }
        } else if ("pip".equals(spec.buildSystem())) {
            if (!catalogHasBuildSystemFamily(catalog, "pip")) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "PIP_UNSUPPORTED",
                        "pip is declared but no pip combination is recorded in the compatibility catalog.",
                        null,
                        "Use a recorded Python template family, or select Maven/Gradle/npm.",
                        templateRef));
            }
        } else if ("go".equals(spec.buildSystem())) {
            if (!catalogHasBuildSystemFamily(catalog, "go")) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "GO_UNSUPPORTED",
                        "go is declared but no Go combination is recorded in the compatibility catalog.",
                        null,
                        "Use a recorded Go template family, or select Maven/Gradle/npm/pip.",
                        templateRef));
            }
        } else if ("dotnet".equals(spec.buildSystem())) {
            if (!catalogHasBuildSystemFamily(catalog, "dotnet")) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "DOTNET_UNSUPPORTED",
                        "dotnet is declared but no .NET combination is recorded in the compatibility catalog.",
                        null,
                        "Use a recorded .NET template family, or select a recorded build system.",
                        templateRef));
            }
        } else if (!"maven".equals(spec.buildSystem())) {
            diagnostics.add(PlanDiagnostic.blocked(
                    "BUILD_SYSTEM_UNSUPPORTED",
                    "Unsupported build system: " + spec.buildSystem(),
                    "ForgeX supports Maven and catalog-verified Gradle combinations.",
                    null,
                    templateRef));
        }
        boolean buildSystemDeclared = false;
        for (JsonNode declared : templateManifest.path("buildSystems")) {
            if (spec.buildSystem().equals(declared.asText())) {
                buildSystemDeclared = true;
            }
        }
        if (!templateManifest.path("buildSystems").isEmpty() && !buildSystemDeclared) {
            diagnostics.add(PlanDiagnostic.blocked(
                    "BUILD_SYSTEM_MISMATCH",
                    "Template does not support the '" + spec.buildSystem() + "' build system.",
                    "Select a template that declares '" + spec.buildSystem() + "' in buildSystems.",
                    null,
                    templateRef));
        }
        boolean javaMatches = false;
        for (JsonNode version : templateManifest.path("compatibility").path("java")) {
            if (spec.javaVersion().equals(version.asText())) {
                javaMatches = true;
            }
        }
        if (!javaMatches) {
            diagnostics.add(PlanDiagnostic.blocked(
                    "TEMPLATE_COMPATIBILITY_MISMATCH",
                    "Template does not declare compatibility with Java " + spec.javaVersion() + ".",
                    null,
                    "Use a template that supports this Java version.",
                    templateRef));
        }
    }

    /** True when the catalog records at least one non-blocked family for the build system (ADR-010, ADR-044). */
    private static boolean catalogHasBuildSystemFamily(CompatibilityCatalog catalog, String buildSystem) {
        return catalog.projectFamilies().values().stream()
                .anyMatch(family -> buildSystem.equals(family.buildSystem()) && !family.isBlocked());
    }

    // ------------------------------------------------------------------ capabilities

    private CapabilityResolution resolveCapabilities(
            ProjectSpec spec,
            TemplatePackageRecord templateRecord,
            JsonNode templateManifest,
            List<PlanDiagnostic> diagnostics) {
        CapabilityResolution resolution = new CapabilityResolution();

        for (JsonNode capability : templateManifest.path("providesCapabilities")) {
            String capabilityId = capability.asText();
            Optional<CapabilityDefinition> definition = capabilityRepository.findById(capabilityId);
            if (definition.isEmpty()) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "CAPABILITY_UNKNOWN",
                        "Template provides unknown capability '" + capabilityId + "'.",
                        "The capability is not in the active catalog; update the template or catalog.",
                        null,
                        PlanDiagnostic.RelatedSelection.template(templateRecord.packageId())));
                continue;
            }
            if ("provider-only".equals(definition.get().satisfaction())) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "CAPABILITY_UNSATISFIED",
                        "Capability '" + capabilityId + "' cannot be satisfied by a template, only by a provider.",
                        null,
                        "Select a provider for this capability.",
                        PlanDiagnostic.RelatedSelection.template(templateRecord.packageId())));
                continue;
            }
            resolution.satisfiedPrimary.put(capabilityId, templateRecord.packageId());
        }

        Map<String, List<CapabilitySelection>> byCapability = new LinkedHashMap<>();
        spec.capabilities()
                .forEach(selection -> byCapability
                        .computeIfAbsent(selection.capability(), id -> new ArrayList<>())
                        .add(selection));

        for (Map.Entry<String, List<CapabilitySelection>> entry : byCapability.entrySet()) {
            String capabilityId = entry.getKey();
            List<CapabilitySelection> selections = entry.getValue();
            Optional<CapabilityDefinition> definition = capabilityRepository.findById(capabilityId);
            if (definition.isEmpty() || !definition.get().isSelectable()) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "CAPABILITY_UNKNOWN",
                        "Capability '" + capabilityId + "' is not in the active catalog or is not selectable.",
                        null,
                        "Choose a capability from the catalog.",
                        relatedFor(selections)));
                continue;
            }
            List<CapabilitySelection> primaries = selections.stream()
                    .filter(s -> "primary".equals(s.selection()))
                    .toList();
            List<CapabilitySelection> supportings = selections.stream()
                    .filter(s -> "supporting".equals(s.selection()))
                    .toList();
            boolean alreadyProvided = resolution.satisfiedPrimary.containsKey(capabilityId);
            int primaryCount = primaries.size() + (alreadyProvided ? 1 : 0);
            if (definition.get().singlePrimary() && primaryCount > 1) {
                List<String> claimed = new ArrayList<>();
                if (alreadyProvided) {
                    claimed.add("template:" + templateRecord.packageId());
                }
                primaries.forEach(selection -> claimed.add(selection.providerId()));
                List<PlanDiagnostic.RelatedSelection> related = new ArrayList<>(relatedFor(selections));
                related.add(PlanDiagnostic.RelatedSelection.template(templateRecord.packageId()));
                diagnostics.add(PlanDiagnostic.blocked(
                        "CAPABILITY_MULTIPLE_PRIMARY",
                        "Capability '" + capabilityId + "' allows only one primary provider but " + primaryCount
                                + " were selected (" + claimed + ").",
                        "Two incompatible implementations would both claim the capability.",
                        "Keep one primary provider, or change the other to supporting if the capability allows it.",
                        related));
                continue;
            }
            if (primaries.isEmpty() && supportings.isEmpty() && !alreadyProvided) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "CAPABILITY_PRIMARY_REQUIRED",
                        "Capability '" + capabilityId + "' has no implementation selected.",
                        null,
                        "Select a primary provider for this capability.",
                        relatedFor(selections)));
                continue;
            }
            if (!supportings.isEmpty() && !definition.get().allowSupporting()) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "CAPABILITY_SUPPORTING_NOT_ALLOWED",
                        "Capability '" + capabilityId + "' does not allow supporting implementations.",
                        null,
                        "Select it as primary or drop the supporting selection.",
                        relatedFor(selections)));
                continue;
            }
            for (CapabilitySelection selection : selections) {
                if (selection.providerId() == null) {
                    continue;
                }
                resolveProviderForSelection(
                        spec, definition.get(), selection, templateRecord.projectKind(), resolution, diagnostics);
            }
        }

        expandRequirements(resolution, diagnostics);
        checkFeatureCoverage(spec, templateRecord, templateManifest, resolution, diagnostics);
        return resolution;
    }

    private void resolveProviderForSelection(
            ProjectSpec spec,
            CapabilityDefinition definition,
            CapabilitySelection selection,
            String templateProjectKind,
            CapabilityResolution resolution,
            List<PlanDiagnostic> diagnostics) {
        String capabilityId = selection.capability();
        var related = List.of(PlanDiagnostic.RelatedSelection.provider(capabilityId, selection.providerId()));
        List<ProviderPackageRecord> versions = providerRepository.listVersions(selection.providerId()).stream()
                .filter(record -> record.lifecycleStatus() == LifecycleStatus.ENABLED)
                .filter(record -> record.validationStatus() == ValidationStatus.VALID)
                .filter(record -> record.visibility() == dev.forgex.core.packages.PackageVisibility.SHARED)
                .toList();
        if (versions.isEmpty()) {
            diagnostics.add(PlanDiagnostic.blocked(
                    "PROVIDER_NOT_FOUND",
                    "No enabled provider '" + selection.providerId() + "' is installed.",
                    "Install and enable the provider package first.",
                    null,
                    related));
            return;
        }
        VersionRange range;
        try {
            range = VersionRange.parse(selection.providerVersionRange());
        } catch (IllegalArgumentException e) {
            diagnostics.add(PlanDiagnostic.blocked(
                    "PROVIDER_VERSION_UNAVAILABLE",
                    "Invalid provider version range: " + selection.providerVersionRange(),
                    null,
                    null,
                    related));
            return;
        }
        Optional<ProviderPackageRecord> chosen = versions.stream()
                .filter(record -> range.matches(record.version()))
                .max(Comparator.comparing(record -> SemVer.parse(record.version())));
        if (chosen.isEmpty()) {
            List<String> available = versions.stream()
                    .map(InstalledPackageRecord::version)
                    .sorted()
                    .toList();
            diagnostics.add(PlanDiagnostic.blocked(
                    "PROVIDER_VERSION_UNAVAILABLE",
                    "Provider '" + selection.providerId() + "' has no enabled version matching "
                            + selection.providerVersionRange() + "; available: " + available + ".",
                    null,
                    null,
                    related));
            return;
        }
        ProviderPackageRecord record = chosen.get();
        PackagePolicy policy = packagePolicy.get();
        PackagePolicy.Decision policyDecision = policy.checkProvider(record.packageId(), record.version());
        if (!policyDecision.approved()) {
            diagnostics.add(PlanDiagnostic.blocked(
                    policyDecision.code(),
                    policyDecision.reason(),
                    null,
                    "Ask an administrator to approve this package in the organization package policy.",
                    related));
            return;
        }
        PackagePolicy.Decision licenseDecision = policy.checkLicense(record.license(), "Provider", record.packageId());
        if (!licenseDecision.approved()) {
            diagnostics.add(PlanDiagnostic.blocked(
                    licenseDecision.code(),
                    licenseDecision.reason(),
                    null,
                    "Choose a provider with an allowed license or ask an administrator to extend the policy.",
                    related));
            return;
        }
        addDeprecationWarning(record, "Provider", related.get(0), diagnostics);
        JsonNode manifest = Json.parseJson(record.manifestJson());
        SelectedProvider selectedProvider = new SelectedProvider(record, selection, manifest);
        if (!selectedProvider.declaresCapability(capabilityId)) {
            diagnostics.add(PlanDiagnostic.blocked(
                    "CAPABILITY_NOT_IMPLEMENTED",
                    "Provider '" + record.packageId() + "' does not implement capability '" + capabilityId + "'.",
                    null,
                    "Select a provider that declares this capability.",
                    related));
            return;
        }
        if (!checkProviderCompatibility(manifest, spec, record, templateProjectKind, capabilityId, diagnostics)) {
            return;
        }
        resolution.selected.put(capabilityId + "#" + selection.selection(), selectedProvider);
        if ("primary".equals(selection.selection())) {
            resolution.satisfiedPrimary.put(capabilityId, record.packageId());
        } else {
            resolution.satisfiedSupporting.put(capabilityId, record.packageId());
        }
    }

    /** Organization template files must not collide with template/provider outputs (V2.1). */
    private void checkOrganizationTemplateCollisions(OutputPlan outputs, List<PlanDiagnostic> diagnostics) {
        OrganizationTemplate template = organizationTemplate.get();
        if (!template.enabled()) {
            return;
        }
        for (OrganizationTemplate.FileTemplate file : template.files()) {
            if (outputs.createdPaths.contains(file.path())) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "ORG_TEMPLATE_COLLISION",
                        "Organization template file '" + file.path() + "' collides with a generated project file.",
                        "Rename the organization template file or remove the conflicting template/provider output."));
            }
        }
    }

    /**
     * Packages whose manifest declares a {@code deprecation} block resolve with a
     * {@code PACKAGE_DEPRECATED} warning (V2.2 discovery metadata); the plan still builds, and the
     * message names the replacement when one is declared.
     */
    private static void addDeprecationWarning(
            InstalledPackageRecord record,
            String kind,
            PlanDiagnostic.RelatedSelection related,
            List<PlanDiagnostic> diagnostics) {
        JsonNode deprecation = Json.parseJson(record.manifestJson()).path("deprecation");
        if (!deprecation.isObject()) {
            return;
        }
        String status = deprecation.path("status").asText("deprecated");
        String message = deprecation.path("message").asText("");
        String replacement = deprecation.hasNonNull("replacementId")
                ? deprecation.path("replacementId").asText()
                : null;
        diagnostics.add(PlanDiagnostic.warning(
                "PACKAGE_DEPRECATED",
                kind + " '" + record.packageId() + "@" + record.version() + "' is " + status
                        + (message.isBlank() ? "." : ": " + message),
                "Generated projects still build, but the package is no longer maintained.",
                replacement == null
                        ? "Choose a supported alternative package."
                        : "Use replacement '" + replacement + "' instead.",
                related));
    }

    private boolean checkProviderCompatibility(
            JsonNode manifest,
            ProjectSpec spec,
            ProviderPackageRecord record,
            String templateProjectKind,
            String capabilityId,
            List<PlanDiagnostic> diagnostics) {
        var related = List.of(PlanDiagnostic.RelatedSelection.provider(capabilityId, record.packageId()));
        boolean javaMatches = false;
        for (JsonNode version : manifest.path("compatibility").path("java")) {
            if (spec.javaVersion().equals(version.asText())) {
                javaMatches = true;
            }
        }
        if (!javaMatches) {
            diagnostics.add(PlanDiagnostic.blocked(
                    "PROVIDER_COMPATIBILITY_MISMATCH",
                    "Provider '" + record.packageId() + "' does not declare compatibility with Java "
                            + spec.javaVersion() + ".",
                    null,
                    null,
                    related));
            return false;
        }
        JsonNode templates = manifest.path("compatibility").path("templates");
        if (templates.isArray() && templates.size() > 0) {
            boolean templateMatches = false;
            for (JsonNode entry : templates) {
                if (spec.templateId().equals(entry.path("id").asText())) {
                    templateMatches = true;
                }
            }
            if (!templateMatches) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "PROVIDER_COMPATIBILITY_MISMATCH",
                        "Provider '" + record.packageId() + "' does not declare compatibility with template '"
                                + spec.templateId() + "'.",
                        null,
                        null,
                        related));
                return false;
            }
        }
        // Project-family scoping (V3.0, ADR-044): providers may declare the families they support;
        // a mismatch blocks with a clear diagnostic instead of silently generating wrong code.
        JsonNode families = manifest.path("compatibility").path("projectFamilies");
        if (families.isArray() && families.size() > 0) {
            boolean familyMatches = false;
            for (JsonNode family : families) {
                if (templateProjectKind != null && templateProjectKind.equals(family.asText())) {
                    familyMatches = true;
                }
            }
            if (!familyMatches) {
                List<String> declared = new ArrayList<>();
                families.forEach(family -> declared.add(family.asText()));
                diagnostics.add(PlanDiagnostic.blocked(
                        "PROVIDER_FAMILY_MISMATCH",
                        "Provider '" + record.packageId() + "' does not support the '" + templateProjectKind
                                + "' project family; it declares support for " + declared + ".",
                        "The provider's implementation semantics do not match this language/framework.",
                        "Choose a provider that supports this project family, or drop the selection.",
                        related));
                return false;
            }
        }
        return true;
    }

    private void expandRequirements(CapabilityResolution resolution, List<PlanDiagnostic> diagnostics) {
        Set<String> reported = new HashSet<>();
        boolean changed = true;
        int rounds = 0;
        while (changed && rounds < 10) {
            changed = false;
            rounds++;
            for (SelectedProvider provider : List.copyOf(resolution.selected.values())) {
                for (JsonNode requirement : provider.manifest.path("requires")) {
                    if (requirement.path("optional").asBoolean(false)) {
                        continue;
                    }
                    String capabilityId = requirement.path("capability").asText();
                    if (capabilityId.isBlank()
                            || resolution.satisfiedPrimary.containsKey(capabilityId)
                            || resolution.satisfiedSupporting.containsKey(capabilityId)) {
                        List<String> allowed = new ArrayList<>();
                        requirement.path("providers").forEach(id -> allowed.add(id.asText()));
                        if (!allowed.isEmpty() && resolution.satisfiedPrimary.containsKey(capabilityId)) {
                            String actual = resolution.satisfiedPrimary.get(capabilityId);
                            if (actual != null && !allowed.contains(actual)) {
                                String key = "unsat:" + provider.record.packageId() + ":" + capabilityId;
                                if (reported.add(key)) {
                                    diagnostics.add(PlanDiagnostic.blocked(
                                            "PROVIDER_REQUIREMENT_UNSATISFIED",
                                            "Provider '" + provider.record.packageId()
                                                    + "' requires the '" + capabilityId
                                                    + "' capability to be satisfied by " + allowed
                                                    + ", but it is satisfied by '" + actual + "'.",
                                            "The implementation would run against the wrong foundation.",
                                            "Select the required provider for this capability, or choose a"
                                                    + " compatible implementation.",
                                            List.of(
                                                    PlanDiagnostic.RelatedSelection.provider(
                                                            capabilityId, provider.record.packageId()),
                                                    PlanDiagnostic.RelatedSelection.provider(capabilityId, actual))));
                                }
                            }
                        }
                        continue;
                    }
                    List<ProviderPackageRecord> candidates =
                            providerRepository.listEnabledByCapability(capabilityId).stream()
                                    .filter(candidate -> resolution.selected.values().stream()
                                            .noneMatch(existing ->
                                                    existing.record.instanceId().equals(candidate.instanceId())))
                                    .toList();
                    if (candidates.size() == 1) {
                        ProviderPackageRecord implied = candidates.get(0);
                        JsonNode manifest = Json.parseJson(implied.manifestJson());
                        SelectedProvider selectedProvider = new SelectedProvider(implied, null, manifest);
                        if (!selectedProvider.declaresCapability(capabilityId)) {
                            continue;
                        }
                        resolution.selected.put(capabilityId + "#primary", selectedProvider);
                        resolution.satisfiedPrimary.put(capabilityId, implied.packageId());
                        diagnostics.add(PlanDiagnostic.info(
                                "PROVIDER_IMPLIED",
                                "Capability '" + capabilityId + "' implied provider '"
                                        + implied.packageId() + "' required by '"
                                        + provider.record.packageId() + "'.",
                                PlanDiagnostic.RelatedSelection.provider(capabilityId, provider.record.packageId())));
                        changed = true;
                    } else if (candidates.isEmpty()) {
                        String key = "missing:" + provider.record.packageId() + ":" + capabilityId;
                        if (reported.add(key)) {
                            diagnostics.add(PlanDiagnostic.blocked(
                                    "PROVIDER_REQUIREMENT_UNSATISFIED",
                                    "Provider '" + provider.record.packageId() + "' requires the '"
                                            + capabilityId
                                            + "' capability, but no enabled provider implements it.",
                                    null,
                                    "Install and enable a provider for this capability.",
                                    PlanDiagnostic.RelatedSelection.provider(
                                            capabilityId, provider.record.packageId())));
                        }
                    } else {
                        String key = "ambiguous:" + provider.record.packageId() + ":" + capabilityId;
                        if (reported.add(key)) {
                            List<String> ids = candidates.stream()
                                    .map(ProviderPackageRecord::packageId)
                                    .sorted()
                                    .toList();
                            diagnostics.add(PlanDiagnostic.blocked(
                                    "PROVIDER_REQUIREMENT_AMBIGUOUS",
                                    "Capability '" + capabilityId + "' required by '"
                                            + provider.record.packageId()
                                            + "' could be satisfied by several providers: " + ids + ".",
                                    null,
                                    "Select one of the candidates explicitly.",
                                    PlanDiagnostic.RelatedSelection.provider(
                                            capabilityId, provider.record.packageId())));
                        }
                    }
                }
            }
        }
    }

    private void checkFeatureCoverage(
            ProjectSpec spec,
            TemplatePackageRecord templateRecord,
            JsonNode templateManifest,
            CapabilityResolution resolution,
            List<PlanDiagnostic> diagnostics) {
        for (JsonNode required : templateManifest.path("requiredCapabilities")) {
            String capabilityId = required.path("capability").asText();
            SelectedProvider provider = resolution.selected.get(capabilityId + "#primary");
            if (provider == null) {
                provider = resolution.selected.get(capabilityId + "#supporting");
            }
            if (provider == null) {
                continue;
            }
            final SelectedProvider selectedProvider = provider;
            List<String> missing = new ArrayList<>();
            required.path("features").forEach(feature -> {
                if (!selectedProvider.features.contains(feature.asText())) {
                    missing.add(feature.asText());
                }
            });
            if (!missing.isEmpty()) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "CAPABILITY_FEATURE_REQUIRED",
                        "Provider '" + selectedProvider.record.packageId() + "' lacks features required by '"
                                + templateRecord.packageId() + "' for '" + capabilityId + "': " + missing + ".",
                        "The template hard-requires these features; generated output would be incomplete.",
                        "Choose a provider that implements the required features.",
                        PlanDiagnostic.RelatedSelection.provider(capabilityId, selectedProvider.record.packageId())));
            }
        }

        for (SelectedProvider provider : resolution.selected.values()) {
            if (provider.selection() == null || provider.selection().capability() == null) {
                continue;
            }
            String capabilityId = provider.selection().capability();
            capabilityRepository.findById(capabilityId).ifPresent(definition -> {
                List<String> missing = definition.baselineFeatures().stream()
                        .filter(feature -> !provider.features.contains(feature))
                        .toList();
                if (!missing.isEmpty()) {
                    boolean acknowledged = spec.acknowledgedWarnings().contains("CAPABILITY_FEATURE_GAP");
                    diagnostics.add(PlanDiagnostic.warning(
                            "CAPABILITY_FEATURE_GAP",
                            "Provider '" + provider.record.packageId() + "' lacks baseline features of '" + capabilityId
                                    + "': " + missing + ".",
                            acknowledged
                                    ? "Acknowledged by the user; generated output covers only the declared features."
                                    : "Generated output would cover only the declared features.",
                            "Choose a provider that implements the baseline features, or acknowledge this warning.",
                            PlanDiagnostic.RelatedSelection.provider(capabilityId, provider.record.packageId())));
                }
            });
        }
    }

    private void collectDeclaredConflicts(
            Map<String, SelectedProvider> selected, CapabilityResolution resolution, List<PlanDiagnostic> diagnostics) {
        for (SelectedProvider provider : selected.values()) {
            for (JsonNode conflict : provider.manifest.path("conflicts")) {
                JsonNode with = conflict.path("with");
                boolean matches = false;
                List<PlanDiagnostic.RelatedSelection> related = new ArrayList<>();
                related.add(PlanDiagnostic.RelatedSelection.provider(
                        with.hasNonNull("capabilityId")
                                ? with.path("capabilityId").asText()
                                : null,
                        provider.record.packageId()));
                if (with.hasNonNull("providerId")) {
                    String otherId = with.path("providerId").asText();
                    matches = selected.values().stream()
                            .anyMatch(other -> other != provider
                                    && other.record.packageId().equals(otherId));
                    related.add(PlanDiagnostic.RelatedSelection.provider(null, otherId));
                } else if (with.hasNonNull("capabilityId")) {
                    String capabilityId = with.path("capabilityId").asText();
                    String mode = with.path("selection").asText("any");
                    if ("primary".equals(mode)) {
                        matches = resolution.satisfiedPrimary.containsKey(capabilityId);
                    } else if ("supporting".equals(mode)) {
                        matches = resolution.satisfiedSupporting.containsKey(capabilityId);
                    } else {
                        matches = resolution.satisfiedPrimary.containsKey(capabilityId)
                                || resolution.satisfiedSupporting.containsKey(capabilityId);
                    }
                }
                if (!matches) {
                    continue;
                }
                diagnostics.add(new PlanDiagnostic(
                        "PROVIDER_CONFLICT",
                        "error".equals(conflict.path("severity").asText("error"))
                                ? PlanDiagnostic.Severity.BLOCKED
                                : PlanDiagnostic.Severity.WARNING,
                        conflict.path("message").asText("Provider conflict declared."),
                        null,
                        conflict.path("remediation").asText(null),
                        related));
            }
        }
    }

    // ------------------------------------------------------------------ dependencies

    private DependencyResolution resolveDependencies(
            TemplatePackageRecord templateRecord,
            JsonNode templateManifest,
            Map<String, SelectedProvider> selected,
            CompatibilityCatalog catalog,
            boolean allowUncatalogedVersions,
            List<PlanDiagnostic> diagnostics) {
        DependencyResolution resolution = new DependencyResolution();
        PackagePolicy policy = packagePolicy.get();
        CompatibilityMatrix matrix = compatibilityMatrix.get();
        collectDependencies(
                "template",
                templateRecord,
                templateManifest.path("dependencies"),
                catalog,
                allowUncatalogedVersions,
                policy,
                matrix,
                resolution,
                diagnostics);
        selected.values().stream()
                .sorted(Comparator.comparing(provider -> provider.record.packageId()))
                .forEach(provider -> collectDependencies(
                        "provider",
                        provider.record,
                        provider.manifest.path("dependencies"),
                        catalog,
                        allowUncatalogedVersions,
                        policy,
                        matrix,
                        resolution,
                        diagnostics));
        resolution.resolved.addAll(resolution.byCoordinates.values().stream()
                .sorted(Comparator.comparing(PlanDependency::groupId).thenComparing(PlanDependency::artifactId))
                .toList());
        return resolution;
    }

    private void collectDependencies(
            String ownerType,
            InstalledPackageRecord owner,
            JsonNode dependencies,
            CompatibilityCatalog catalog,
            boolean allowUncatalogedVersions,
            PackagePolicy policy,
            CompatibilityMatrix matrix,
            DependencyResolution resolution,
            List<PlanDiagnostic> diagnostics) {
        for (JsonNode dependency : dependencies) {
            String groupId = dependency.path("groupId").asText();
            String artifactId = dependency.path("artifactId").asText();
            String scope = dependency.path("scope").asText("compile");
            boolean optional = dependency.path("optional").asBoolean(false);
            String classifier = dependency.hasNonNull("classifier")
                    ? dependency.path("classifier").asText()
                    : null;
            String type = dependency.path("type").asText("jar");
            String coordinates = groupId + ":" + artifactId
                    + (classifier == null ? "" : ":" + classifier)
                    + ("jar".equals(type) ? "" : ":" + type);

            String version;
            String catalogKey = null;
            String license = null;
            if (dependency.hasNonNull("versionRef")) {
                catalogKey = dependency.path("versionRef").asText();
                var pin = catalog.artifact(catalogKey);
                if (pin.isEmpty()) {
                    diagnostics.add(PlanDiagnostic.blocked(
                            "DEPENDENCY_NOT_IN_CATALOG",
                            "versionRef '" + catalogKey + "' is not in compatibility catalog "
                                    + catalog.catalogVersion() + ".",
                            "Dependency versions must resolve through the central catalog (ADR-024).",
                            "Pin the artifact in the compatibility catalog or reference an existing key.",
                            PlanDiagnostic.RelatedSelection.provider(null, owner.packageId())));
                    continue;
                }
                version = pin.get().version();
                license = pin.get().license();
            } else {
                version = dependency.path("version").asText();
                if (!allowUncatalogedVersions) {
                    diagnostics.add(PlanDiagnostic.blocked(
                            "UNCATALOGED_VERSION",
                            "Direct dependency version '" + coordinates + ":" + version
                                    + "' bypasses the compatibility catalog.",
                            "Uncataloged versions cannot be verified together.",
                            "Reference a catalog key or enable uncataloged versions explicitly.",
                            PlanDiagnostic.RelatedSelection.provider(null, owner.packageId())));
                    continue;
                }
                diagnostics.add(PlanDiagnostic.warning(
                        "UNCATALOGED_VERSION_ALLOWED",
                        "Uncataloged version '" + coordinates + ":" + version + "' allowed by operator.",
                        null,
                        null,
                        PlanDiagnostic.RelatedSelection.provider(null, owner.packageId())));
            }

            PackagePolicy.Decision policyDecision = policy.checkDependency(catalogKey, version, coordinates, license);
            if (!policyDecision.approved()) {
                diagnostics.add(PlanDiagnostic.blocked(
                        policyDecision.code(),
                        policyDecision.reason(),
                        null,
                        "Ask an administrator to approve this dependency in the organization package policy.",
                        PlanDiagnostic.RelatedSelection.provider(null, owner.packageId())));
                continue;
            }
            if (catalogKey != null && !matrix.dependencyVersionAllowed(catalogKey, version)) {
                diagnostics.add(PlanDiagnostic.blocked(
                        CompatibilityMatrix.ORG_DEPENDENCY_NOT_ALLOWED,
                        "Dependency '" + coordinates + "' version " + version
                                + " is outside the organization compatibility matrix range '"
                                + matrix.dependencyRange(catalogKey) + "'.",
                        null,
                        "Ask an administrator to update the organization compatibility matrix or the catalog pin.",
                        PlanDiagnostic.RelatedSelection.provider(null, owner.packageId())));
                continue;
            }

            PlanDependency.Owner request = new PlanDependency.Owner(ownerType, owner.packageId(), owner.version());
            PlanDependency existing = resolution.byCoordinates.get(coordinates);
            List<PlanDependency.Exclusion> exclusions = new ArrayList<>();
            dependency
                    .path("exclusions")
                    .forEach(exclusion -> exclusions.add(new PlanDependency.Exclusion(
                            exclusion.path("groupId").asText(),
                            exclusion.path("artifactId").asText())));
            if (existing == null) {
                resolution.byCoordinates.put(
                        coordinates,
                        new PlanDependency(
                                groupId,
                                artifactId,
                                version,
                                scope,
                                optional,
                                classifier,
                                type,
                                catalogKey,
                                exclusions,
                                new ArrayList<>(List.of(request))));
                continue;
            }
            if (!existing.version().equals(version)) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "DEPENDENCY_VERSION_CONFLICT",
                        "Conflicting versions for '" + coordinates + "': " + existing.version()
                                + " (requested by "
                                + existing.requestedBy().get(0).id() + ") vs " + version
                                + " (requested by " + owner.packageId() + ").",
                        "Maven would pick one version arbitrarily; ForgeX never does.",
                        "Align the versionRef keys of the participating packages.",
                        PlanDiagnostic.RelatedSelection.provider(null, owner.packageId())));
                continue;
            }
            existing.requestedBy().add(request);
            for (PlanDependency.Exclusion exclusion : exclusions) {
                if (!existing.exclusions().contains(exclusion)) {
                    existing.exclusions().add(exclusion);
                }
            }
            diagnostics.add(PlanDiagnostic.info(
                    "DEPENDENCY_DEDUPLICATED",
                    "Identical dependency '" + coordinates + ":" + version + "' merged.",
                    PlanDiagnostic.RelatedSelection.provider(null, owner.packageId())));
        }
    }

    // ------------------------------------------------------------------ outputs

    private OutputPlan resolveOutputs(
            ProjectSpec spec,
            TemplatePackageRecord templateRecord,
            JsonNode templateManifest,
            Map<String, SelectedProvider> selected,
            List<PlanDiagnostic> diagnostics) {
        OutputPlan plan = new OutputPlan();
        Map<String, JsonNode> slots = new LinkedHashMap<>();
        templateManifest.path("slots").forEach(slot -> slots.put(slot.path("id").asText(), slot));

        for (JsonNode file : templateManifest.path("files")) {
            String target = expandPlaceholders(file.path("target").asText(), spec);
            String problem = pathProblem(target);
            if (problem != null) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "OUTPUT_PATH_INVALID",
                        "Template output '" + target + "' is invalid: " + problem,
                        null,
                        null,
                        PlanDiagnostic.RelatedSelection.template(templateRecord.packageId())));
                continue;
            }
            if (!plan.createdPaths.add(target)) {
                diagnostics.add(PlanDiagnostic.blocked(
                        "OUTPUT_COLLISION",
                        "Multiple create owners for '" + target + "'.",
                        null,
                        null,
                        PlanDiagnostic.RelatedSelection.template(templateRecord.packageId())));
                continue;
            }
            plan.outputs.add(new PlanOutput(
                    target, "create", null, "template", templateRecord.packageId(), templateRecord.version()));
        }

        List<SelectedProvider> providers = selected.values().stream()
                .sorted(Comparator.comparing(provider -> provider.record.packageId()))
                .toList();
        for (SelectedProvider provider : providers) {
            JsonNode generation = provider.manifest.path("generation");
            JsonNode contributions = generation.path("contributions");
            for (JsonNode contribution : contributions) {
                String slotId = contribution.path("slot").asText();
                JsonNode slot = slots.get(slotId);
                if (slot == null) {
                    diagnostics.add(PlanDiagnostic.blocked(
                            "TEMPLATE_SLOT_MISSING",
                            "Provider '" + provider.record.packageId() + "' requires slot '" + slotId
                                    + "' that template '" + templateRecord.packageId() + "' does not expose.",
                            null,
                            "Use a template that declares this slot.",
                            PlanDiagnostic.RelatedSelection.provider(null, provider.record.packageId())));
                    continue;
                }
                plan.contributionCounts.merge(slotId, 1, Integer::sum);
                String kind = slot.path("kind").asText();
                String strategy = contribution.path("strategy").asText();
                if (!strategyAllowedForKind(kind, strategy)) {
                    diagnostics.add(PlanDiagnostic.blocked(
                            "CONTRIBUTION_STRATEGY_MISMATCH",
                            "Contribution strategy '" + strategy + "' does not match slot '" + slotId + "' of kind '"
                                    + kind + "'.",
                            null,
                            null,
                            PlanDiagnostic.RelatedSelection.provider(null, provider.record.packageId())));
                    continue;
                }
                if ("files".equals(kind) || "root-files".equals(kind)) {
                    String target = contribution.path("target").asText(null);
                    if (target == null || target.isBlank()) {
                        diagnostics.add(PlanDiagnostic.blocked(
                                "OUTPUT_PATH_INVALID",
                                "Provider '" + provider.record.packageId() + "' contributes to slot '" + slotId
                                        + "' without a target path.",
                                null,
                                null,
                                PlanDiagnostic.RelatedSelection.provider(null, provider.record.packageId())));
                        continue;
                    }
                    String root = expandPlaceholders(slot.path("targetRoot").asText(), spec);
                    String path = "root-files".equals(kind)
                            ? expandPlaceholders(target, spec)
                            : expandPlaceholders(root + "/" + target, spec);
                    String problem = pathProblem(path);
                    if (problem != null) {
                        diagnostics.add(PlanDiagnostic.blocked(
                                "OUTPUT_PATH_INVALID",
                                "Provider output '" + path + "' is invalid: " + problem,
                                null,
                                null,
                                PlanDiagnostic.RelatedSelection.provider(null, provider.record.packageId())));
                        continue;
                    }
                    if ("create".equals(strategy) && !plan.createdPaths.add(path)) {
                        diagnostics.add(PlanDiagnostic.blocked(
                                "OUTPUT_COLLISION",
                                "Multiple create owners for '" + path + "'.",
                                null,
                                null,
                                PlanDiagnostic.RelatedSelection.provider(null, provider.record.packageId())));
                        continue;
                    }
                    if ("replace".equals(strategy) && !plan.createdPaths.contains(path)) {
                        diagnostics.add(PlanDiagnostic.blocked(
                                "OUTPUT_REPLACE_CONFLICT",
                                "Provider '" + provider.record.packageId() + "' replaces '" + path
                                        + "' which no template file creates.",
                                null,
                                null,
                                PlanDiagnostic.RelatedSelection.provider(null, provider.record.packageId())));
                        continue;
                    }
                    plan.outputs.add(new PlanOutput(
                            path,
                            strategy,
                            slotId,
                            "provider",
                            provider.record.packageId(),
                            provider.record.version()));
                }
            }

            // V1.2 scaffolding entries produce one output per declared table.
            for (JsonNode entry : generation.path("scaffolding")) {
                for (ProjectSpec.ScaffoldTable table : spec.scaffolding()) {
                    String path = expandPlaceholders(entry.path("target").asText(), spec)
                            .replace("${className}", pascalCase(table.name()))
                            .replace("${tableName}", table.name());
                    String problem = pathProblem(path);
                    if (problem != null) {
                        diagnostics.add(PlanDiagnostic.blocked(
                                "OUTPUT_PATH_INVALID",
                                "Scaffolding output '" + path + "' is invalid: " + problem,
                                null,
                                null,
                                PlanDiagnostic.RelatedSelection.provider(null, provider.record.packageId())));
                        continue;
                    }
                    if (!plan.createdPaths.add(path)) {
                        diagnostics.add(PlanDiagnostic.blocked(
                                "OUTPUT_COLLISION",
                                "Multiple create owners for scaffolding output '" + path + "'.",
                                null,
                                null,
                                PlanDiagnostic.RelatedSelection.provider(null, provider.record.packageId())));
                        continue;
                    }
                    plan.outputs.add(new PlanOutput(
                            path, "create", null, "provider", provider.record.packageId(), provider.record.version()));
                }
            }
        }

        slots.keySet().forEach(slotId -> plan.contributionCounts.putIfAbsent(slotId, 0));
        return plan;
    }

    private static boolean strategyAllowedForKind(String kind, String strategy) {
        return switch (kind) {
            case "files", "root-files" -> "create".equals(strategy) || "replace".equals(strategy);
            case "maven-dependencies", "config-yaml", "config-properties" -> "structured-merge".equals(strategy);
            case "documentation" -> "append-block".equals(strategy);
            default -> false;
        };
    }

    private String expandPlaceholders(String path, ProjectSpec spec) {
        return path.replace("${packagePath}", spec.packagePath()).replace("${artifactId}", spec.artifactId());
    }

    private static String pathProblem(String path) {
        if (path == null || path.isBlank()) {
            return "path must not be empty";
        }
        if (path.startsWith("/") || path.endsWith("/")) {
            return "path must be relative and must not end with '/'";
        }
        if (path.contains("\\") || path.contains("//")) {
            return "path must use single forward slashes";
        }
        for (String segment : path.split("/", -1)) {
            if (segment.equals(".") || segment.equals("..")) {
                return "path must not contain dot segments";
            }
            if (!segment.matches("[A-Za-z0-9._-]{1,255}")) {
                return "path segments may only use ASCII letters, digits, '.', '_' and '-'";
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ plan assembly

    private JsonNode buildPlan(
            ProjectSpec spec,
            TemplatePackageRecord templateRecord,
            TemplatePackageRecord parentTemplateRecord,
            JsonNode templateManifest,
            CapabilityResolution capabilities,
            Map<String, SelectedProvider> selected,
            DependencyResolution dependencies,
            OutputPlan outputs,
            List<PlanDiagnostic> diagnostics,
            CompatibilityCatalog catalog) {
        ObjectNode root = Json.mapper().createObjectNode();
        root.put("schemaVersion", "1");
        root.put("generatorVersion", generatorVersion);
        root.put("catalogVersion", catalog.catalogVersion());
        if (spec.parameters() != null && spec.parameters().isObject()) {
            root.set("parameters", spec.parameters());
        }

        ObjectNode template = root.putObject("template");
        template.put("id", templateRecord.packageId());
        template.put("version", templateRecord.version());
        template.put("packageSha256", templateRecord.manifestSha256());
        template.put("trustLevel", templateRecord.trustLevel().name());
        if (parentTemplateRecord != null) {
            ObjectNode parentTemplate = root.putObject("parentTemplate");
            parentTemplate.put("id", parentTemplateRecord.packageId());
            parentTemplate.put("version", parentTemplateRecord.version());
            parentTemplate.put("packageSha256", parentTemplateRecord.manifestSha256());
            parentTemplate.put("trustLevel", parentTemplateRecord.trustLevel().name());
        }

        ObjectNode project = root.putObject("project");
        project.put("groupId", spec.groupId());
        project.put("artifactId", spec.artifactId());
        project.put("name", spec.name());
        if (spec.description() != null) {
            project.put("description", spec.description());
        }
        project.put("packageName", spec.packageName());
        project.put("version", spec.projectVersion());
        project.put("javaVersion", spec.javaVersion());
        project.put("buildSystem", spec.buildSystem());

        Set<String> capabilityOrder = new LinkedHashSet<>();
        capabilities.satisfiedPrimary.keySet().forEach(capabilityOrder::add);
        capabilities.satisfiedSupporting.keySet().forEach(capabilityOrder::add);
        List<String> orderedCapabilities = new ArrayList<>(capabilityOrder);
        orderedCapabilities.sort(String::compareTo);
        ArrayNode capabilityNodes = root.putArray("capabilities");
        for (String capabilityId : orderedCapabilities) {
            ObjectNode node = capabilityNodes.addObject();
            node.put("capability", capabilityId);
            boolean templateProvided =
                    templateRecord.packageId().equals(capabilities.satisfiedPrimary.get(capabilityId));
            node.put(
                    "selection",
                    templateProvided || capabilities.satisfiedPrimary.containsKey(capabilityId)
                            ? "primary"
                            : "supporting");
            node.put("providedBy", templateProvided ? "template" : "provider");
            if (!templateProvided) {
                SelectedProvider provider = findProviderForCapability(selected, capabilityId);
                if (provider != null) {
                    ObjectNode providerNode = node.putObject("provider");
                    providerNode.put("id", provider.record.packageId());
                    providerNode.put("version", provider.record.version());
                    providerNode.put("packageSha256", provider.record.manifestSha256());
                    providerNode.put("trustLevel", provider.record.trustLevel().name());
                    if (provider.selection() != null
                            && provider.selection().configuration() != null
                            && provider.selection().configuration().isObject()
                            && !provider.selection().configuration().isEmpty()) {
                        node.set("configuration", provider.selection().configuration());
                    }
                }
            }
        }

        ArrayNode scaffoldingNodes = root.putArray("scaffolding");
        CompatibilityCatalog.ScaffoldingTypes scaffoldingTypes =
                scaffoldingTypesFor(catalog, templateRecord.projectKind());
        for (ProjectSpec.ScaffoldTable table : spec.scaffolding()) {
            ObjectNode tableNode = scaffoldingNodes.addObject();
            tableNode.put("tableName", table.name());
            tableNode.put("className", pascalCase(table.name()));
            tableNode.put("packageName", spec.packageName());
            ArrayNode columnNodes = tableNode.putArray("columns");
            for (ProjectSpec.ScaffoldColumn column : table.columns()) {
                ObjectNode columnNode = columnNodes.addObject();
                columnNode.put("name", column.name());
                columnNode.put("camelName", camelCase(column.name()));
                columnNode.put("javaType", languageTypeFor(column.type(), scaffoldingTypes));
                columnNode.put("sqlType", sqlTypeFor(column, scaffoldingTypes));
                columnNode.put("nullable", column.nullable());
                columnNode.put("primaryKey", column.primaryKey());
                if (column.length() != null) {
                    columnNode.put("length", column.length());
                }
            }
        }

        ArrayNode dependencyNodes = root.putArray("dependencies");
        for (PlanDependency dependency : dependencies.resolved) {
            ObjectNode node = dependencyNodes.addObject();
            node.put("groupId", dependency.groupId());
            node.put("artifactId", dependency.artifactId());
            node.put("version", dependency.version());
            node.put("scope", dependency.scope());
            node.put("optional", dependency.optional());
            if (dependency.classifier() != null) {
                node.put("classifier", dependency.classifier());
            }
            if (dependency.catalogKey() != null) {
                node.put("catalogKey", dependency.catalogKey());
            }
            if (dependency.exclusions() != null && !dependency.exclusions().isEmpty()) {
                ArrayNode exclusions = node.putArray("exclusions");
                dependency.exclusions().stream()
                        .sorted(Comparator.comparing(PlanDependency.Exclusion::groupId)
                                .thenComparing(PlanDependency.Exclusion::artifactId))
                        .forEach(exclusion -> {
                            ObjectNode exclusionNode = exclusions.addObject();
                            exclusionNode.put("groupId", exclusion.groupId());
                            exclusionNode.put("artifactId", exclusion.artifactId());
                        });
            }
            ArrayNode requestedBy = node.putArray("requestedBy");
            dependency.requestedBy().stream()
                    .sorted(Comparator.comparing(PlanDependency.Owner::type).thenComparing(PlanDependency.Owner::id))
                    .forEach(request -> {
                        ObjectNode ownerNode = requestedBy.addObject();
                        ownerNode.put("type", request.type());
                        ownerNode.put("id", request.id());
                        ownerNode.put("version", request.version());
                    });
        }

        ArrayNode fileNodes = root.putArray("files");
        outputs.outputs.stream().sorted(Comparator.comparing(PlanOutput::path)).forEach(output -> {
            ObjectNode node = fileNodes.addObject();
            node.put("path", output.path());
            node.put("strategy", output.strategy());
            if (output.slot() != null) {
                node.put("slot", output.slot());
            }
            ObjectNode owner = node.putObject("owner");
            owner.put("type", output.ownerType());
            owner.put("id", output.ownerId());
            owner.put("version", output.ownerVersion());
        });

        ArrayNode slotNodes = root.putArray("slots");
        templateManifest.path("slots").forEach(slot -> {
            ObjectNode node = slotNodes.addObject();
            node.put("id", slot.path("id").asText());
            node.put("kind", slot.path("kind").asText());
            node.put("merge", slot.path("merge").asText());
            if (slot.hasNonNull("target")) {
                node.put("target", slot.path("target").asText());
            }
            if (slot.hasNonNull("targetRoot")) {
                node.put("targetRoot", slot.path("targetRoot").asText());
            }
            node.put(
                    "contributionCount",
                    outputs.contributionCounts.getOrDefault(slot.path("id").asText(), 0));
        });

        ArrayNode diagnosticNodes = root.putArray("diagnostics");
        for (PlanDiagnostic diagnostic : diagnostics) {
            ObjectNode node = diagnosticNodes.addObject();
            node.put("code", diagnostic.code());
            node.put("severity", diagnostic.severity().name().toLowerCase(java.util.Locale.ROOT));
            node.put("message", diagnostic.message());
            if (diagnostic.impact() != null) {
                node.put("impact", diagnostic.impact());
            }
            if (diagnostic.remediation() != null) {
                node.put("remediation", diagnostic.remediation());
            }
            ArrayNode related = node.putArray("relatedSelections");
            diagnostic.relatedSelections().forEach(selection -> {
                ObjectNode selectionNode = related.addObject();
                if (selection.capability() != null) {
                    selectionNode.put("capability", selection.capability());
                }
                if (selection.providerId() != null) {
                    selectionNode.put("providerId", selection.providerId());
                }
                if (selection.templateId() != null) {
                    selectionNode.put("templateId", selection.templateId());
                }
            });
        }

        ObjectNode build = root.putObject("build");
        // Build verification is catalog-driven (V3.0, ADR-044): the family's buildVerification
        // block supplies tool + args; without it the legacy Maven command applies unchanged.
        CompatibilityCatalog.ProjectFamily family =
                catalog.projectFamily(templateRecord.projectKind()).orElse(null);
        List<String> buildCommand =
                family == null ? List.of() : family.buildCommand().orElse(List.of());
        boolean familyDriven = !buildCommand.isEmpty();
        build.put("system", familyDriven ? family.buildSystem() : "maven");
        build.put("javaVersion", spec.javaVersion());
        catalog.mavenTested().stream().findFirst().ifPresent(version -> build.put("mavenVersion", version));
        if (family != null && family.springBootVersion() != null) {
            build.put("springBootVersion", family.springBootVersion());
        }
        ArrayNode command = build.putArray("command");
        (familyDriven ? buildCommand : List.of("mvn", "-B", "verify")).forEach(command::add);

        ArrayNode environment = root.putArray("environmentRequirements");
        selected.values().stream()
                .sorted(Comparator.comparing(provider -> provider.record.packageId()))
                .forEach(provider -> provider.manifest
                        .path("generation")
                        .path("environment")
                        .forEach(variable -> {
                            ObjectNode node = environment.addObject();
                            node.put("name", variable.path("name").asText());
                            node.put("description", variable.path("description").asText());
                            node.put("required", variable.path("required").asBoolean(false));
                            node.put("sensitive", variable.path("sensitive").asBoolean(false));
                        }));

        ArrayNode requiredConfiguration = root.putArray("requiredConfiguration");
        selected.values().stream()
                .sorted(Comparator.comparing(provider -> provider.record.packageId()))
                .forEach(provider -> {
                    if (provider.manifest.hasNonNull("configurationSchema")) {
                        ObjectNode node = requiredConfiguration.addObject();
                        node.put("key", provider.record.packageId() + ".configuration");
                        node.put("description", "Configuration required by " + provider.record.name() + ".");
                        node.put("sensitive", false);
                    }
                });

        ArrayNode acknowledged = root.putArray("acknowledgedWarnings");
        spec.acknowledgedWarnings().forEach(acknowledged::add);

        OrganizationTemplate orgTemplate = organizationTemplate.get();
        if (orgTemplate.enabled()) {
            ArrayNode orgFiles = root.putArray("organizationFiles");
            for (OrganizationTemplate.FileTemplate file : orgTemplate.files()) {
                ObjectNode node = orgFiles.addObject();
                node.put("path", file.path());
                node.put("content", file.content());
            }
        }

        DependencyMirrors mirrors = dependencyMirrors.get();
        if (mirrors.enabled()) {
            ArrayNode mirrorNodes = root.putArray("dependencyMirrors");
            for (DependencyMirrors.Mirror mirror : mirrors.mirrors()) {
                ObjectNode node = mirrorNodes.addObject();
                node.put("id", mirror.id());
                node.put("url", mirror.url());
            }
        }

        // planHash over canonical JSON excluding planId and createdAt (ADR-022).
        String canonical = CanonicalJson.serialize(root);
        String planHash = Sha256.hex(canonical);
        root.put("planHash", planHash);
        root.put("planId", idGenerator.generate());
        root.put("createdAt", Instant.now(clock).toString());
        return root;
    }

    private SelectedProvider findProviderForCapability(Map<String, SelectedProvider> selected, String capabilityId) {
        SelectedProvider provider = selected.get(capabilityId + "#primary");
        return provider != null ? provider : selected.get(capabilityId + "#supporting");
    }

    private static List<PlanDiagnostic.RelatedSelection> relatedFor(List<CapabilitySelection> selections) {
        return selections.stream()
                .filter(selection -> selection.providerId() != null)
                .map(selection ->
                        PlanDiagnostic.RelatedSelection.provider(selection.capability(), selection.providerId()))
                .toList();
    }

    private CompatibilityCatalog activeCatalog() {
        CompatibilityCatalog catalog = compatibilityRepository
                .findActive()
                .map(stored ->
                        dev.forgex.core.catalog.CatalogParsers.parseCompatibility(Json.parseJson(stored.contentJson())))
                .orElseThrow(() ->
                        new ForgeXException(ApiErrorCode.INTERNAL_ERROR, "No active compatibility catalog is loaded."));
        // V2.0 organization baseline: settings-level artifact version overrides are applied on top
        // of the stored catalog (unknown keys are ignored).
        return dev.forgex.core.catalog.CompatibilityCatalogOverrides.apply(catalog, catalogOverrides.get());
    }
}
