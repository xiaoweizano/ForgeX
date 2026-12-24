package dev.forgex.core.generator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.hash.Sha256;
import dev.forgex.core.packages.CanonicalJson;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.InstalledPackageRecord;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.LifecycleStatus;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.ProviderPackageRecord;
import dev.forgex.core.packages.TemplatePackageRecord;
import dev.forgex.core.packages.ValidationStatus;
import dev.forgex.core.packages.ports.PackageBlobStore;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.resolver.PlanDiagnostic;
import dev.forgex.core.resolver.Resolver;
import dev.forgex.core.validator.ArchiveInspection;
import dev.forgex.core.validator.ArchiveInspector;
import dev.forgex.core.validator.ArchiveLimits;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Renders an immutable generation plan into project files and a deterministic ZIP.
 *
 * <p>Safety rules: templates render through the restricted {@link FreeMarkerRenderer}; package
 * archives are re-inspected and their SHA-256 digests verified; every output path is normalized and
 * validated; file counts/sizes are bounded; the rendered file set must equal the plan's file
 * inventory. The report and ZIP use fixed timestamps and sorted entries for byte-identical output.
 */
public class Generator {

    public static final String REPORT_PATH = "forgex-generation-report.json";

    private static final JsonSchema PLAN_SCHEMA = loadPlanSchema();

    private final TemplatePackageRepository templateRepository;
    private final ProviderPackageRepository providerRepository;
    private final PackageBlobStore blobStore;
    private final ArchiveInspector archiveInspector;
    private final ArchiveLimits archiveLimits;
    private final GenerationLimits limits;
    private final FreeMarkerRenderer renderer;
    private final String generatorVersion;

    public Generator(
            TemplatePackageRepository templateRepository,
            ProviderPackageRepository providerRepository,
            PackageBlobStore blobStore,
            ArchiveInspector archiveInspector,
            ArchiveLimits archiveLimits,
            GenerationLimits limits,
            FreeMarkerRenderer renderer,
            String generatorVersion) {
        this.templateRepository = templateRepository;
        this.providerRepository = providerRepository;
        this.blobStore = blobStore;
        this.archiveInspector = archiveInspector;
        this.archiveLimits = archiveLimits;
        this.limits = limits;
        this.renderer = renderer;
        this.generatorVersion = generatorVersion;
    }

    public GeneratedProject generate(JsonNode plan) {
        validatePlan(plan);
        String planHash = plan.path("planHash").asText();

        TemplatePackageRecord templateRecord = loadTemplate(plan.path("template"));
        LoadedPackage template = loadArchive(PackageType.TEMPLATE, templateRecord);
        JsonNode templateManifest = template.manifest;

        // Single-level template inheritance: render the parent template's files first when the
        // plan declares a parentTemplate, then let the child template override the same targets.
        // The effective manifest (parent slots and dependencies merged under the child's) drives
        // slot lookups and dependency injection for the whole render.
        TemplatePackageRecord parentRecord = null;
        JsonNode parentRef = plan.path("parentTemplate");
        LoadedPackage parentPackage = null;
        if (parentRef.isObject()) {
            parentRecord = loadTemplate(parentRef);
            if (!parentRecord
                    .manifestSha256()
                    .equals(parentRef.path("packageSha256").asText())) {
                throw GenerationException.blocked(
                        "PACKAGE_INTEGRITY_FAILED",
                        "Parent template digest in the plan does not match the installed package.",
                        "Re-resolve the plan against the current package registry.");
            }
            parentPackage = loadArchive(PackageType.TEMPLATE, parentRecord);
            templateManifest = dev.forgex.core.resolver.TemplateInheritance.effectiveManifest(
                    templateManifest, parentPackage.manifest);
        }

        Map<String, ProviderSource> providers = loadProviders(plan, template);
        JsonNode templateParameters = prepareTemplateParameters(templateManifest, template.contents, plan);

        Map<String, Object> baseModel = buildModel(plan, templateParameters);
        Map<String, byte[]> files = new TreeMap<>();

        if (parentPackage != null) {
            for (JsonNode fileDeclaration : parentPackage.manifest.path("files")) {
                String source = fileDeclaration.path("source").asText();
                byte[] content = readSource(parentPackage.contents(), source);
                String target = expandPath(fileDeclaration.path("target").asText(), plan.path("project"));
                requireSafePath(target);
                boolean rendered = source.endsWith(".ftl");
                byte[] output = rendered ? renderBytes(source, content, withConfig(baseModel, Map.of())) : content;
                addFile(files, target, output, true);
            }
        }

        String templateRoot = "files";
        for (JsonNode fileDeclaration : templateManifest.path("files")) {
            String source = fileDeclaration.path("source").asText();
            byte[] content = readSourceWithFallback(template.contents(), parentPackage, source);
            String target = expandPath(fileDeclaration.path("target").asText(), plan.path("project"));
            requireSafePath(target);
            boolean rendered = source.endsWith(".ftl");
            byte[] output = rendered ? renderBytes(source, content, withConfig(baseModel, Map.of())) : content;
            // The child template deterministically overrides the inherited parent base at the same
            // target; collisions with provider contributions later are still hard errors.
            files.remove(target);
            addFile(files, target, output, true);
        }

        Map<String, JsonNode> slots = new LinkedHashMap<>();
        templateManifest.path("slots").forEach(slot -> slots.put(slot.path("id").asText(), slot));

        Map<String, List<byte[]>> configFragments = new LinkedHashMap<>();
        Map<String, List<byte[]>> propertiesFragments = new LinkedHashMap<>();
        Map<String, List<String[]>> documentationBlocks = new LinkedHashMap<>();

        List<ProviderSource> orderedProviders = new ArrayList<>(providers.values());
        orderedProviders.sort(Comparator.comparing(provider -> provider.record.packageId()));
        for (ProviderSource provider : orderedProviders) {
            JsonNode generation = provider.manifest.path("generation");
            for (JsonNode contribution : generation.path("contributions")) {
                String slotId = contribution.path("slot").asText();
                JsonNode slot = slots.get(slotId);
                if (slot == null) {
                    throw GenerationException.blocked(
                            "TEMPLATE_SLOT_MISSING",
                            "Provider '" + provider.record.packageId() + "' requires slot '" + slotId
                                    + "' that the template does not expose.",
                            "Align the provider's declared slots with the template.");
                }
                String kind = slot.path("kind").asText();
                String strategy = contribution.path("strategy").asText();
                if (!strategyAllowed(kind, strategy)) {
                    throw GenerationException.blocked(
                            "CONTRIBUTION_STRATEGY_MISMATCH",
                            "Contribution strategy '" + strategy + "' does not match slot '" + slotId + "' kind '"
                                    + kind + "'.",
                            "Fix the provider contribution strategy.");
                }
                String source = contribution.path("source").asText();
                byte[] content = readSource(provider.contents(), source);
                Map<String, Object> model = withConfig(
                        baseModel,
                        SimpleModel.toPlain(provider.configuration) instanceof Map
                                ? (Map<String, Object>) SimpleModel.toPlain(provider.configuration)
                                : Map.of());
                switch (kind) {
                    case "files", "root-files" -> {
                        // V3.3: root-files contributions target project-relative paths directly
                        // (e.g. Dockerfile, docker-compose.yml); files slot targets sit under targetRoot.
                        String target;
                        if ("root-files".equals(kind)) {
                            target = expandPath(contribution.path("target").asText(), plan.path("project"));
                        } else {
                            String targetRoot =
                                    expandPath(slot.path("targetRoot").asText(), plan.path("project"));
                            target = expandPath(
                                    targetRoot + "/"
                                            + contribution.path("target").asText(),
                                    plan.path("project"));
                        }
                        requireSafePath(target);
                        byte[] output = source.endsWith(".ftl") ? renderBytes(source, content, model) : content;
                        boolean replace = "replace".equals(strategy);
                        if (replace && !files.containsKey(target)) {
                            throw GenerationException.blocked(
                                    "OUTPUT_REPLACE_CONFLICT",
                                    "Provider '" + provider.record.packageId() + "' replaces '" + target
                                            + "' which no template file creates.",
                                    "Change the strategy to create or target an existing base file.");
                        }
                        addFile(files, target, output, !replace);
                    }
                    case "config-yaml" -> {
                        String target = expandPath(slot.path("target").asText(), plan.path("project"));
                        requireSafePath(target);
                        configFragments
                                .computeIfAbsent(target, key -> new ArrayList<>())
                                .add(renderBytes(source, content, model));
                    }
                    case "config-properties" -> {
                        String target = expandPath(slot.path("target").asText(), plan.path("project"));
                        requireSafePath(target);
                        propertiesFragments
                                .computeIfAbsent(target, key -> new ArrayList<>())
                                .add(renderBytes(source, content, model));
                    }
                    case "documentation" -> {
                        String target = expandPath(slot.path("target").asText(), plan.path("project"));
                        requireSafePath(target);
                        String block = renderText(source, content, model);
                        documentationBlocks
                                .computeIfAbsent(target, key -> new ArrayList<>())
                                .add(new String[] {provider.record.packageId(), block});
                    }
                    default ->
                        throw GenerationException.blocked(
                                "TEMPLATE_SLOT_MISSING",
                                "Unsupported slot kind '" + kind + "'.",
                                "Use one of the documented slot kinds.");
                }
            }

            // V1.2 CRUD scaffolding: render each scaffolding template once per table from the
            // project spec, exposing the table (className, tableName, packageName, columns) as
            // `table` in the model. No tables → no files.
            for (JsonNode entry : generation.path("scaffolding")) {
                String source = entry.path("source").asText();
                byte[] content = readSource(provider.contents(), source);
                for (JsonNode table : plan.path("scaffolding")) {
                    Map<String, Object> model = withConfig(
                            baseModel,
                            SimpleModel.toPlain(provider.configuration) instanceof Map
                                    ? (Map<String, Object>) SimpleModel.toPlain(provider.configuration)
                                    : Map.of());
                    Map<String, Object> tableModel = new LinkedHashMap<>(model);
                    tableModel.put("table", SimpleModel.toPlain(table));
                    String target = expandScaffoldPath(entry.path("target").asText(), plan.path("project"), table);
                    requireSafePath(target);
                    byte[] output = source.endsWith(".ftl") ? renderBytes(source, content, tableModel) : content;
                    addFile(files, target, output, true);
                }
            }
        }

        for (Map.Entry<String, List<byte[]>> entry : configFragments.entrySet()) {
            byte[] base = files.get(entry.getKey());
            if (base == null) {
                throw GenerationException.blocked(
                        "OUTPUT_PATH_INVALID",
                        "Configuration slot target '" + entry.getKey() + "' does not exist.",
                        "Make sure the template creates the target file.");
            }
            files.put(entry.getKey(), YamlMergeSupport.merge(entry.getKey(), base, entry.getValue()));
        }
        for (Map.Entry<String, List<byte[]>> entry : propertiesFragments.entrySet()) {
            byte[] base = files.get(entry.getKey());
            if (base == null) {
                throw GenerationException.blocked(
                        "OUTPUT_PATH_INVALID",
                        "Configuration slot target '" + entry.getKey() + "' does not exist.",
                        "Make sure the template creates the target file.");
            }
            files.put(entry.getKey(), PropertiesMergeSupport.merge(entry.getKey(), base, entry.getValue()));
        }
        for (Map.Entry<String, List<String[]>> entry : documentationBlocks.entrySet()) {
            byte[] base = files.get(entry.getKey());
            if (base == null) {
                throw GenerationException.blocked(
                        "OUTPUT_PATH_INVALID",
                        "Documentation slot target '" + entry.getKey() + "' does not exist.",
                        "Make sure the template creates the target file.");
            }
            for (String[] block : entry.getValue()) {
                base = DocumentationBlocks.append(base, block[0], block[1]);
            }
            files.put(entry.getKey(), base);
        }

        injectMavenDependencies(plan, templateManifest, slots, files);
        injectDependencyMirrors(plan, files);
        injectOrganizationFiles(plan, files, baseModel);

        verifyPlanInventory(plan, files);
        verifyLimits(files);

        JsonNode report = buildReport(plan, templateRecord, orderedProviders, files);
        Map<String, byte[]> zipEntries = new TreeMap<>(files);
        zipEntries.put(REPORT_PATH, CanonicalJson.serialize(report).getBytes(StandardCharsets.UTF_8));
        byte[] zip = DeterministicZip.build(zipEntries);
        if (zip.length > limits.maxZipBytes()) {
            throw GenerationException.blocked(
                    "GENERATED_ARCHIVE_TOO_LARGE",
                    "Generated archive exceeds " + limits.maxZipBytes() + " bytes.",
                    "Reduce the generated project size.");
        }
        return new GeneratedProject(planHash, files, zip, Sha256.hex(zip), report);
    }

    // ------------------------------------------------------------------ plan/package loading

    private static void validatePlan(JsonNode plan) {
        if (plan == null || !plan.isObject()) {
            throw GenerationException.failed("PLAN_INVALID", "Generation plan must be an object.");
        }
        Set<ValidationMessage> errors = PLAN_SCHEMA.validate(plan);
        if (!errors.isEmpty()) {
            List<String> messages =
                    errors.stream().limit(10).map(error -> error.getMessage()).toList();
            throw GenerationException.failed("PLAN_INVALID", "Generation plan does not match schema v1: " + messages);
        }
    }

    private TemplatePackageRecord loadTemplate(JsonNode templateRef) {
        String id = templateRef.path("id").asText();
        String version = templateRef.path("version").asText();
        TemplatePackageRecord record = templateRepository.listVersions(id).stream()
                .filter(candidate -> candidate.version().equals(version))
                .findFirst()
                .orElseThrow(() -> GenerationException.blocked(
                        "PACKAGE_NOT_FOUND",
                        "Template '" + id + "@" + version + "' is not installed.",
                        "Re-import the template package."));
        requireUsable(record);
        if (!record.manifestSha256().equals(templateRef.path("packageSha256").asText())) {
            throw GenerationException.blocked(
                    "PACKAGE_INTEGRITY_FAILED",
                    "Template digest in the plan does not match the installed package.",
                    "Re-resolve the plan against the current package registry.");
        }
        return record;
    }

    private Map<String, ProviderSource> loadProviders(JsonNode plan, LoadedPackage template) {
        Map<String, ObjectNode> configurations = new LinkedHashMap<>();
        TreeMap<String, String> providerVersions = new TreeMap<>();
        for (JsonNode capability : plan.path("capabilities")) {
            JsonNode providerRef = capability.path("provider");
            if (!providerRef.isObject()) {
                continue;
            }
            String id = providerRef.path("id").asText();
            String version = providerRef.path("version").asText();
            providerVersions.put(id, version);
            if (capability.hasNonNull("configuration")
                    && capability.get("configuration").isObject()) {
                ObjectNode existing = configurations.get(id);
                if (existing == null) {
                    configurations.put(
                            id, (ObjectNode) capability.get("configuration").deepCopy());
                } else {
                    List<String> conflicts = new ArrayList<>();
                    configurations.put(
                            id,
                            SimpleModel.deepMerge(
                                    existing, (ObjectNode) capability.get("configuration"), "", conflicts));
                    if (!conflicts.isEmpty()) {
                        throw new GenerationException(
                                GenerationException.Kind.BLOCKED,
                                List.of(PlanDiagnostic.blocked(
                                        "CONFIG_INVALID",
                                        "Conflicting configurations for provider '" + id + "': " + conflicts,
                                        "Provide one configuration per provider.")));
                    }
                }
            }
        }

        Map<String, ProviderSource> providers = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : providerVersions.entrySet()) {
            String id = entry.getKey();
            String version = entry.getValue();
            ProviderPackageRecord record = providerRepository.listVersions(id).stream()
                    .filter(candidate -> candidate.version().equals(version))
                    .findFirst()
                    .orElseThrow(() -> GenerationException.blocked(
                            "PACKAGE_NOT_FOUND",
                            "Provider '" + id + "@" + version + "' is not installed.",
                            "Re-import the provider package."));
            requireUsable(record);
            LoadedPackage loaded = loadArchive(PackageType.PROVIDER, record);
            JsonNode configSchemaPath = loaded.manifest.path("configurationSchema");
            JsonNode configuration;
            JsonNode provided = configurations.get(id);
            if (configSchemaPath.isTextual()) {
                byte[] schemaBytes = loaded.contents.get(configSchemaPath.asText());
                if (schemaBytes == null) {
                    throw GenerationException.blocked(
                            "CONFIG_SCHEMA_MISSING",
                            "Provider '" + id + "' declares a configuration schema that is not in the archive.",
                            "Fix the provider package.");
                }
                configuration =
                        ConfigSupport.prepare(parseJsonBytes(schemaBytes), provided, "Configuration for '" + id + "'");
            } else if (provided != null && !provided.isEmpty()) {
                throw GenerationException.blocked(
                        "CONFIG_INVALID",
                        "Provider '" + id + "' has no configuration schema but configuration was supplied.",
                        "Remove the configuration or add a schema to the provider.");
            } else {
                configuration = Json.mapper().createObjectNode();
            }
            providers.put(id, new ProviderSource(record, loaded.manifest, loaded.contents, configuration));
        }
        return providers;
    }

    private JsonNode prepareTemplateParameters(JsonNode templateManifest, Map<String, byte[]> contents, JsonNode plan) {
        JsonNode schemaPath = templateManifest.path("parametersSchema");
        if (!schemaPath.isTextual()) {
            throw GenerationException.blocked(
                    "CONFIG_SCHEMA_MISSING", "Template declares no parameters schema.", "Fix the template package.");
        }
        byte[] schemaBytes = contents.get(schemaPath.asText());
        if (schemaBytes == null) {
            throw GenerationException.blocked(
                    "CONFIG_SCHEMA_MISSING",
                    "Template parameters schema is missing from the archive.",
                    "Fix the template package.");
        }
        JsonNode provided = plan.path("parameters");
        return ConfigSupport.prepare(parseJsonBytes(schemaBytes), provided, "Template parameters");
    }

    private LoadedPackage loadArchive(PackageType type, InstalledPackageRecord record) {
        byte[] archive;
        try {
            archive = blobStore.read(type, record.archiveStorageKey());
        } catch (ForgeXException e) {
            throw GenerationException.failed("STORAGE_UNAVAILABLE", "Could not read the installed package archive.");
        }
        if (!Sha256.hex(archive).equals(record.archiveSha256())) {
            throw GenerationException.blocked(
                    "PACKAGE_INTEGRITY_FAILED",
                    "Package '" + record.packageId() + "@" + record.version()
                            + "' archive digest does not match the registry.",
                    "Re-import the package.");
        }
        ArchiveInspection inspection = archiveInspector.inspect(type, archive, archiveLimits);
        if (inspection.report().hasErrors() || inspection.manifestBytes() == null) {
            throw GenerationException.blocked(
                    "PACKAGE_CORRUPT",
                    "Package '" + record.packageId() + "@" + record.version() + "' failed re-inspection.",
                    "Re-import the package.");
        }
        JsonNode manifest;
        try {
            manifest = Json.parseYaml(new String(inspection.manifestBytes(), StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw GenerationException.blocked(
                    "PACKAGE_CORRUPT", "Package manifest could not be parsed.", "Re-import the package.");
        }
        if (!CanonicalJson.serialize(manifest).equals(record.manifestJson())) {
            throw GenerationException.blocked(
                    "PACKAGE_INTEGRITY_FAILED",
                    "Package manifest does not match the installed registry record.",
                    "Re-import the package.");
        }
        return new LoadedPackage(record, manifest, inspection.contents());
    }

    private static void requireUsable(InstalledPackageRecord record) {
        if (record.lifecycleStatus() != LifecycleStatus.ENABLED
                || record.validationStatus() != ValidationStatus.VALID) {
            throw GenerationException.blocked(
                    "PACKAGE_NOT_ENABLED",
                    "Package '" + record.packageId() + "@" + record.version() + "' is not enabled and valid.",
                    "Enable the package version and re-resolve the plan.");
        }
    }

    // ------------------------------------------------------------------ rendering

    private Map<String, Object> buildModel(JsonNode plan, JsonNode templateParameters) {
        JsonNode project = plan.path("project");
        Map<String, Object> projectModel = new LinkedHashMap<>();
        projectModel.put("groupId", project.path("groupId").asText());
        projectModel.put("artifactId", project.path("artifactId").asText());
        projectModel.put("name", project.path("name").asText());
        if (project.hasNonNull("description")) {
            projectModel.put("description", project.path("description").asText());
        }
        projectModel.put("packageName", project.path("packageName").asText());
        projectModel.put("version", project.path("version").asText());
        projectModel.put("javaVersion", project.path("javaVersion").asText());
        // V3.3: the build system requested by the specification (validated against the template),
        // so provider templates can branch per build tool even when a template's family shares a
        // project kind with a different build system (e.g. the Spring Boot Gradle template).
        projectModel.put("buildSystem", project.path("buildSystem").asText());

        Map<String, Object> model = new LinkedHashMap<>();
        model.put("project", projectModel);
        model.put("parameters", SimpleModel.toPlain(templateParameters));
        model.put("javaVersion", project.path("javaVersion").asText());
        model.put(
                "springBootVersion",
                plan.path("build").path("springBootVersion").asText(""));
        List<Object> dependencies = new ArrayList<>();
        plan.path("dependencies").forEach(dependency -> dependencies.add(SimpleModel.toPlain(dependency)));
        model.put("dependencies", dependencies);
        List<Object> environment = new ArrayList<>();
        plan.path("environmentRequirements").forEach(variable -> environment.add(SimpleModel.toPlain(variable)));
        model.put("environment", environment);
        // V1.2 CRUD scaffolding metadata: templates and providers may render entities/controllers by
        // iterating `scaffolding` (empty list when the spec carries no schema metadata).
        List<Object> scaffolding = new ArrayList<>();
        plan.path("scaffolding").forEach(table -> scaffolding.add(SimpleModel.toPlain(table)));
        model.put("scaffolding", scaffolding);
        // V3.2: the resolved build block (system, javaVersion, command) so provider templates such
        // as CI workflow generators can branch on the project family's build system without
        // embedding per-family rules in code.
        model.put("build", SimpleModel.toPlain(plan.path("build")));
        return model;
    }

    private static Map<String, Object> withConfig(Map<String, Object> base, Map<String, Object> config) {
        Map<String, Object> model = new LinkedHashMap<>(base);
        model.put("config", config == null ? Map.of() : config);
        return model;
    }

    /** Reads from the child package, falling back to the inherited parent package contents. */
    private byte[] readSourceWithFallback(Map<String, byte[]> contents, LoadedPackage parentPackage, String path) {
        byte[] content = contents.get(path);
        if (content == null && parentPackage != null) {
            byte[] inherited = parentPackage.contents().get(path);
            if (inherited != null) {
                return inherited;
            }
        }
        return readSource(contents, path);
    }

    private byte[] readSource(Map<String, byte[]> contents, String path) {
        byte[] content = contents.get(path);
        if (content == null) {
            throw GenerationException.blocked(
                    "PACKAGE_FILE_MISSING",
                    "Package file '" + path + "' referenced by the manifest is missing.",
                    "Re-import the package.");
        }
        return content;
    }

    private byte[] renderBytes(String name, byte[] source, Map<String, Object> model) {
        String text = new String(source, StandardCharsets.UTF_8);
        return renderer.render(name, text, model, limits.maxFileBytes()).getBytes(StandardCharsets.UTF_8);
    }

    private String renderText(String name, byte[] source, Map<String, Object> model) {
        String text = new String(source, StandardCharsets.UTF_8);
        return renderer.render(name, text, model, limits.maxFileBytes());
    }

    private void addFile(Map<String, byte[]> files, String path, byte[] content, boolean forbidExisting) {
        if (forbidExisting && files.containsKey(path)) {
            throw GenerationException.blocked(
                    "OUTPUT_COLLISION",
                    "Multiple owners create '" + path + "'.",
                    "Resolve the file collision in the template or providers.");
        }
        if (content.length > limits.maxFileBytes()) {
            throw GenerationException.blocked(
                    "GENERATED_FILE_TOO_LARGE",
                    "Generated file '" + path + "' exceeds " + limits.maxFileBytes() + " bytes.",
                    "Reduce the generated file size.");
        }
        files.put(path, content);
    }

    private static String expandPath(String path, JsonNode project) {
        String packageName = project.path("packageName").asText();
        String artifactId = project.path("artifactId").asText();
        return path.replace("${packagePath}", packageName.replace('.', '/')).replace("${artifactId}", artifactId);
    }

    /** Path expansion for scaffolding entries: adds ${className} and ${tableName} placeholders. */
    private static String expandScaffoldPath(String path, JsonNode project, JsonNode table) {
        return expandPath(path, project)
                .replace("${className}", table.path("className").asText())
                .replace("${tableName}", table.path("tableName").asText());
    }

    private static void requireSafePath(String path) {
        if (path == null
                || path.isBlank()
                || path.startsWith("/")
                || path.endsWith("/")
                || path.contains("\\")
                || path.contains("//")) {
            throw GenerationException.blocked(
                    "OUTPUT_PATH_INVALID", "Generated path '" + path + "' is not a safe relative path.", null);
        }
        for (String segment : path.split("/", -1)) {
            if (segment.equals(".") || segment.equals("..") || !segment.matches("[A-Za-z0-9._-]{1,255}")) {
                throw GenerationException.blocked(
                        "OUTPUT_PATH_INVALID", "Generated path '" + path + "' contains an unsafe segment.", null);
            }
        }
    }

    private static boolean strategyAllowed(String kind, String strategy) {
        return switch (kind) {
            case "files", "root-files" -> "create".equals(strategy) || "replace".equals(strategy);
            case "maven-dependencies", "config-yaml", "config-properties" -> "structured-merge".equals(strategy);
            case "documentation" -> "append-block".equals(strategy);
            default -> false;
        };
    }

    // ------------------------------------------------------------------ dependencies and inventory

    private void injectMavenDependencies(
            JsonNode plan, JsonNode templateManifest, Map<String, JsonNode> slots, Map<String, byte[]> files) {
        List<Resolver.PlanDependency> dependencies = new ArrayList<>();
        for (JsonNode dependency : plan.path("dependencies")) {
            List<Resolver.PlanDependency.Exclusion> exclusions = new ArrayList<>();
            dependency
                    .path("exclusions")
                    .forEach(exclusion -> exclusions.add(new Resolver.PlanDependency.Exclusion(
                            exclusion.path("groupId").asText(),
                            exclusion.path("artifactId").asText())));
            dependencies.add(new Resolver.PlanDependency(
                    dependency.path("groupId").asText(),
                    dependency.path("artifactId").asText(),
                    dependency.path("version").asText(),
                    dependency.path("scope").asText("compile"),
                    dependency.path("optional").asBoolean(false),
                    dependency.hasNonNull("classifier")
                            ? dependency.path("classifier").asText()
                            : null,
                    dependency.path("type").asText("jar"),
                    dependency.hasNonNull("catalogKey")
                            ? dependency.path("catalogKey").asText()
                            : null,
                    exclusions,
                    List.of()));
        }
        if (dependencies.isEmpty()) {
            return;
        }
        boolean injected = false;
        for (JsonNode slot : slots.values()) {
            if (!"maven-dependencies".equals(slot.path("kind").asText())) {
                continue;
            }
            String target = expandPath(slot.path("target").asText(), plan.path("project"));
            byte[] buildFile = files.get(target);
            if (buildFile == null) {
                throw GenerationException.blocked(
                        "OUTPUT_PATH_INVALID",
                        "Dependency slot target '" + target + "' does not exist.",
                        "Make sure the template creates the target build file.");
            }
            // The BuildSystem-specific adapter is chosen by the target file (ADR-010): Gradle build
            // files take the marker-based merge, everything else the Maven POM merge.
            boolean gradle = target.endsWith(".gradle") || target.endsWith(".gradle.kts");
            files.put(
                    target,
                    gradle
                            ? GradleBuildSupport.injectDependencies(buildFile, dependencies)
                            : MavenPomSupport.injectDependencies(buildFile, dependencies));
            injected = true;
        }
        if (!injected) {
            throw GenerationException.blocked(
                    "TEMPLATE_SLOT_MISSING",
                    "The plan contains Maven dependencies but the template exposes no maven-dependencies slot.",
                    "Use a template that declares a Maven dependency slot.");
        }
    }

    /**
     * Organization dependency mirrors frozen into the plan (V2.1) are written into the generated
     * build files: Maven POMs get {@code <repositories>/<pluginRepositories>} blocks and Gradle
     * build files get {@code maven { url = uri(...) }} entries in their repositories block. Plans
     * without mirrors leave every file untouched, so existing output stays byte-identical.
     */
    private void injectDependencyMirrors(JsonNode plan, Map<String, byte[]> files) {
        JsonNode mirrorNodes = plan.path("dependencyMirrors");
        if (!mirrorNodes.isArray() || mirrorNodes.isEmpty()) {
            return;
        }
        List<dev.forgex.core.resolver.DependencyMirrors.Mirror> mirrors = new ArrayList<>();
        for (JsonNode node : mirrorNodes) {
            mirrors.add(new dev.forgex.core.resolver.DependencyMirrors.Mirror(
                    node.path("id").asText(), node.path("url").asText()));
        }
        for (Map.Entry<String, byte[]> entry : files.entrySet()) {
            String path = entry.getKey();
            if (path.endsWith(".gradle") || path.endsWith(".gradle.kts")) {
                entry.setValue(GradleBuildSupport.injectMirrors(entry.getValue(), mirrors));
            } else if ("pom.xml".equals(path) || path.endsWith("/pom.xml")) {
                entry.setValue(MavenPomSupport.injectMirrors(entry.getValue(), mirrors));
            }
        }
    }

    /**
     * Custom organization template files frozen in the plan (V2.1) are rendered with the restricted
     * renderer using the regular project model and added to the generated project. A path already
     * created by the template or providers blocks generation.
     */
    private void injectOrganizationFiles(JsonNode plan, Map<String, byte[]> files, Map<String, Object> baseModel) {
        JsonNode organizationFiles = plan.path("organizationFiles");
        if (!organizationFiles.isArray() || organizationFiles.isEmpty()) {
            return;
        }
        for (JsonNode file : organizationFiles) {
            String path = file.path("path").asText();
            requireSafePath(path);
            if (files.containsKey(path)) {
                throw GenerationException.blocked(
                        "ORG_TEMPLATE_COLLISION",
                        "Organization template file '" + path + "' collides with a generated project file.",
                        "Rename the organization template file or remove the conflicting template/provider output.");
            }
            byte[] output = renderBytes(
                    "organization:" + path, file.path("content").asText().getBytes(StandardCharsets.UTF_8), baseModel);
            addFile(files, path, output, true);
        }
    }

    private void verifyPlanInventory(JsonNode plan, Map<String, byte[]> files) {
        TreeSet<String> planPaths = new TreeSet<>();
        plan.path("files").forEach(file -> planPaths.add(file.path("path").asText()));
        plan.path("organizationFiles")
                .forEach(file -> planPaths.add(file.path("path").asText()));
        TreeSet<String> renderedPaths = new TreeSet<>(files.keySet());
        if (!planPaths.equals(renderedPaths)) {
            TreeSet<String> missing = new TreeSet<>(planPaths);
            missing.removeAll(renderedPaths);
            TreeSet<String> extra = new TreeSet<>(renderedPaths);
            extra.removeAll(planPaths);
            throw GenerationException.blocked(
                    "PLAN_FILE_MISMATCH",
                    "Rendered files do not match the plan inventory. Missing: " + missing + "; extra: " + extra + ".",
                    "Re-resolve the plan; templates and providers must not change between resolution and rendering.");
        }
    }

    private void verifyLimits(Map<String, byte[]> files) {
        if (files.size() > limits.maxFiles()) {
            throw GenerationException.blocked(
                    "GENERATED_PROJECT_TOO_LARGE",
                    "Generated project has " + files.size() + " files (limit " + limits.maxFiles() + ").",
                    "Reduce the template or provider file count.");
        }
        long total = 0;
        for (byte[] content : files.values()) {
            total += content.length;
        }
        if (total > limits.maxTotalBytes()) {
            throw GenerationException.blocked(
                    "GENERATED_PROJECT_TOO_LARGE",
                    "Generated project exceeds " + limits.maxTotalBytes() + " bytes.",
                    "Reduce the generated content size.");
        }
    }

    // ------------------------------------------------------------------ report

    private JsonNode buildReport(
            JsonNode plan,
            TemplatePackageRecord templateRecord,
            List<ProviderSource> providers,
            Map<String, byte[]> files) {
        ObjectNode report = Json.mapper().createObjectNode();
        report.put("schemaVersion", "1");
        report.put("planHash", plan.path("planHash").asText());
        report.put("generatorVersion", generatorVersion);
        report.put("catalogVersion", plan.path("catalogVersion").asText());

        ObjectNode template = report.putObject("template");
        template.put("id", templateRecord.packageId());
        template.put("version", templateRecord.version());
        template.put("packageSha256", templateRecord.manifestSha256());

        ArrayNode providerNodes = report.putArray("providers");
        providers.stream()
                .sorted(Comparator.comparing(provider -> provider.record.packageId()))
                .forEach(provider -> {
                    ObjectNode node = providerNodes.addObject();
                    node.put("id", provider.record.packageId());
                    node.put("version", provider.record.version());
                    node.put("packageSha256", provider.record.manifestSha256());
                });

        ArrayNode dependencyNodes = report.putArray("dependencies");
        plan.path("dependencies").forEach(dependency -> {
            ObjectNode node = dependencyNodes.addObject();
            node.put("groupId", dependency.path("groupId").asText());
            node.put("artifactId", dependency.path("artifactId").asText());
            node.put("version", dependency.path("version").asText());
            node.put("scope", dependency.path("scope").asText("compile"));
        });

        ArrayNode diagnosticNodes = report.putArray("diagnostics");
        TreeMap<String, String> diagnostics = new TreeMap<>();
        plan.path("diagnostics")
                .forEach(diagnostic -> diagnostics.put(
                        diagnostic.path("code").asText(),
                        diagnostic.path("severity").asText()));
        diagnostics.forEach((code, severity) -> {
            ObjectNode node = diagnosticNodes.addObject();
            node.put("code", code);
            node.put("severity", severity);
        });

        ArrayNode acknowledged = report.putArray("acknowledgedWarnings");
        TreeSet<String> sortedAcknowledgements = new TreeSet<>();
        plan.path("acknowledgedWarnings").forEach(item -> sortedAcknowledgements.add(item.asText()));
        sortedAcknowledgements.forEach(acknowledged::add);

        ArrayNode fileNodes = report.putArray("files");
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            ObjectNode node = fileNodes.addObject();
            node.put("path", file.getKey());
            node.put("sha256", Sha256.hex(file.getValue()));
            node.put("sizeBytes", file.getValue().length);
        }
        return report;
    }

    // ------------------------------------------------------------------ helpers

    private static JsonNode parseJsonBytes(byte[] content) {
        return Json.parseJson(new String(content, StandardCharsets.UTF_8));
    }

    private static JsonSchema loadPlanSchema() {
        try (InputStream stream =
                Generator.class.getResourceAsStream("/schemas/generation/generation-plan.schema.json")) {
            if (stream == null) {
                throw new IllegalStateException("Missing bundled generation-plan schema");
            }
            return JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                    .getSchema(Json.mapper().readTree(stream));
        } catch (IOException e) {
            throw new IllegalStateException("Could not load the generation-plan schema", e);
        }
    }

    private record LoadedPackage(InstalledPackageRecord record, JsonNode manifest, Map<String, byte[]> contents) {}

    private record ProviderSource(
            ProviderPackageRecord record, JsonNode manifest, Map<String, byte[]> contents, JsonNode configuration) {}
}
