package dev.forgex.core.stacks;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.catalog.ports.CapabilityDefinitionRepository;
import dev.forgex.core.packages.InstalledPackageRecord;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.ProviderPackageRecord;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import dev.forgex.core.resolver.VersionRange;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Approved technology stacks / golden paths (V2.1): administrators curate named combinations of a
 * template, build system and capability providers. Stacks are stored as {@code golden-path.<id>}
 * platform settings (JSON) and validated against the installed packages and the capability catalog
 * on write. They are advisory pre-fills: the resolver stays authoritative when a project is
 * generated from a stack.
 */
public class GoldenPathService {

    private static final String PREFIX = "golden-path.";
    private static final Pattern ID_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9-]{0,63}$");
    private static final Pattern PACKAGE_ID_PATTERN = Pattern.compile("^[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)+$");
    private static final Set<String> BUILD_SYSTEMS = Set.of("maven", "gradle", "npm", "pip", "go", "dotnet");
    private static final Set<String> SELECTIONS = Set.of("primary", "supporting");
    private static final int MAX_CAPABILITIES = 32;

    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    private final CapabilityDefinitionRepository capabilityRepository;
    private final PlatformSettingRepository settingRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public GoldenPathService(
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            CapabilityDefinitionRepository capabilityRepository,
            PlatformSettingRepository settingRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
        this.capabilityRepository = capabilityRepository;
        this.settingRepository = settingRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    /** All stacks, sorted by id. Malformed stored documents are skipped defensively. */
    public List<GoldenPath> list() {
        List<GoldenPath> paths = new ArrayList<>();
        for (Map.Entry<String, String> entry : settingRepository.findAll().entrySet()) {
            if (entry.getKey() == null || !entry.getKey().startsWith(PREFIX)) {
                continue;
            }
            parseStored(entry.getKey().substring(PREFIX.length()), entry.getValue())
                    .ifPresent(paths::add);
        }
        paths.sort(Comparator.comparing(GoldenPath::id));
        return List.copyOf(paths);
    }

    public Optional<GoldenPath> find(String id) {
        if (id == null || !ID_PATTERN.matcher(id).matches()) {
            return Optional.empty();
        }
        String stored = settingRepository.findAll().get(PREFIX + id);
        return stored == null ? Optional.empty() : parseStored(id, stored);
    }

    /** Creates or replaces one stack after validating it against installed packages and capabilities. */
    public GoldenPath save(String id, GoldenPath.Definition definition, String actor, String traceId) {
        if (id == null || !ID_PATTERN.matcher(id).matches()) {
            throw invalid("Stack id must match ^[a-z0-9][a-z0-9-]{0,63}$.");
        }
        GoldenPath validated = validate(id, definition, actor);
        settingRepository.put(PREFIX + id, Json.toJson(toStored(validated)));
        audit("golden-path.save", validated, actor, traceId);
        return validated;
    }

    /** Deletes one stack; returns false when it does not exist. */
    public boolean delete(String id, String actor, String traceId) {
        if (id == null || !ID_PATTERN.matcher(id).matches()) {
            return false;
        }
        Optional<GoldenPath> existing = find(id);
        if (existing.isEmpty()) {
            return false;
        }
        settingRepository.delete(PREFIX + id);
        audit("golden-path.delete", existing.get(), actor, traceId);
        return true;
    }

    private GoldenPath validate(String id, GoldenPath.Definition definition, String actor) {
        if (definition == null) {
            throw invalid("A stack definition is required.");
        }
        String name = definition.name() == null ? "" : definition.name().strip();
        if (name.isEmpty() || name.length() > 120) {
            throw invalid("Stack name is required and must be at most 120 characters.");
        }
        String description =
                definition.description() == null ? "" : definition.description().strip();
        if (description.length() > 500) {
            throw invalid("Stack description must be at most 500 characters.");
        }
        GoldenPath.TemplateRef template = definition.template();
        if (template == null
                || template.id() == null
                || !PACKAGE_ID_PATTERN.matcher(template.id()).matches()) {
            throw invalid("A template id is required (e.g. org.forgex.template.spring-boot-web).");
        }
        if (templateRepository.listVersions(template.id()).isEmpty()) {
            throw invalid("Unknown template package '" + template.id() + "' (no installed versions).");
        }
        String templateRange = validatedRange(template.versionRange(), "template '" + template.id() + "'");

        String buildSystem = definition.build() == null || definition.build().system() == null
                ? "maven"
                : definition.build().system().strip().toLowerCase(java.util.Locale.ROOT);
        if (!BUILD_SYSTEMS.contains(buildSystem)) {
            throw invalid("Stack build system must be one of " + BUILD_SYSTEMS + ".");
        }

        List<GoldenPath.CapabilityRef> capabilities = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        List<GoldenPath.CapabilityRef> input =
                definition.capabilities() == null ? List.of() : definition.capabilities();
        if (input.size() > MAX_CAPABILITIES) {
            throw invalid("A stack may declare at most " + MAX_CAPABILITIES + " capabilities.");
        }
        for (GoldenPath.CapabilityRef capability : input) {
            if (capability == null) {
                throw invalid("Capability entries must not be null.");
            }
            String capabilityId = capability.capability();
            if (capabilityId == null || capabilityId.isBlank()) {
                throw invalid("Every capability entry requires a capability id.");
            }
            if (!seen.add(capabilityId)) {
                throw invalid("Duplicate capability '" + capabilityId + "' in the stack.");
            }
            if (capabilityRepository.findById(capabilityId).isEmpty()) {
                throw invalid("Unknown capability '" + capabilityId + "'.");
            }
            String selection = capability.selection() == null
                    ? "primary"
                    : capability.selection().strip().toLowerCase(java.util.Locale.ROOT);
            if (!SELECTIONS.contains(selection)) {
                throw invalid("Capability '" + capabilityId + "' selection must be 'primary' or 'supporting'.");
            }
            GoldenPath.ProviderRef provider = capability.provider();
            if (provider == null
                    || provider.id() == null
                    || !PACKAGE_ID_PATTERN.matcher(provider.id()).matches()) {
                throw invalid("Capability '" + capabilityId + "' requires a provider id.");
            }
            List<ProviderPackageRecord> versions = providerRepository.listVersions(provider.id());
            if (versions.isEmpty()) {
                throw invalid("Unknown provider package '" + provider.id() + "' (no installed versions).");
            }
            boolean implementsCapability =
                    versions.stream().anyMatch(record -> declaresCapability(record, capabilityId));
            if (!implementsCapability) {
                throw invalid("Provider '" + provider.id() + "' does not implement capability '" + capabilityId + "'.");
            }
            String providerRange = validatedRange(provider.versionRange(), "provider '" + provider.id() + "'");
            capabilities.add(new GoldenPath.CapabilityRef(
                    capabilityId,
                    selection,
                    new GoldenPath.ProviderRef(provider.id(), providerRange),
                    new LinkedHashMap<>(capability.configuration() == null ? Map.of() : capability.configuration())));
        }

        Map<String, Object> parameters =
                new LinkedHashMap<>(definition.parameters() == null ? Map.of() : definition.parameters());
        Instant now = clock.instant();
        return new GoldenPath(
                id,
                name,
                description,
                new GoldenPath.TemplateRef(template.id(), templateRange),
                new GoldenPath.BuildRef(buildSystem),
                capabilities,
                parameters,
                now,
                actor == null || actor.isBlank() ? "system" : actor);
    }

    private static boolean declaresCapability(InstalledPackageRecord record, String capabilityId) {
        try {
            return Json.stringList(Json.parseJson(record.capabilitiesJson())).contains(capabilityId);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static String validatedRange(String range, String subject) {
        if (range == null || range.isBlank()) {
            throw invalid("A version range is required for " + subject + " (use '*' for any version).");
        }
        try {
            VersionRange.parse(range.strip());
        } catch (IllegalArgumentException e) {
            throw invalid("Invalid version range for " + subject + ": " + range + ".");
        }
        return range.strip();
    }

    private Optional<GoldenPath> parseStored(String id, String content) {
        try {
            StoredPath stored = Json.convert(Json.parseJson(content), StoredPath.class);
            return Optional.of(new GoldenPath(
                    id,
                    stored.name(),
                    stored.description(),
                    stored.template(),
                    stored.build(),
                    stored.capabilities(),
                    stored.parameters(),
                    Instant.parse(stored.updatedAt()),
                    stored.updatedBy()));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static StoredPath toStored(GoldenPath path) {
        return new StoredPath(
                path.name(),
                path.description(),
                path.template(),
                path.build(),
                path.capabilities(),
                path.parameters(),
                path.updatedAt().toString(),
                path.updatedBy());
    }

    private void audit(String eventType, GoldenPath path, String actor, String traceId) {
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                eventType,
                actor == null || actor.isBlank() ? "system" : actor,
                "golden-path",
                path.id(),
                Json.toJson(Map.of(
                        "name", path.name(),
                        "templateId", path.template().id(),
                        "capabilities", path.capabilities().size())),
                traceId,
                clock.instant()));
    }

    private static ForgeXException invalid(String message) {
        return new ForgeXException(ApiErrorCode.VALIDATION_FAILED, message);
    }

    /** Storage shape: plain JSON-friendly types (timestamps as ISO strings). */
    private record StoredPath(
            String name,
            String description,
            GoldenPath.TemplateRef template,
            GoldenPath.BuildRef build,
            List<GoldenPath.CapabilityRef> capabilities,
            Map<String, Object> parameters,
            String updatedAt,
            String updatedBy) {}
}
