package dev.forgex.core.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.hash.Sha256;
import dev.forgex.core.catalog.CapabilityDefinition;
import dev.forgex.core.catalog.CompatibilityCatalog;
import dev.forgex.core.catalog.ports.CapabilityDefinitionRepository;
import dev.forgex.core.catalog.ports.CompatibilityCatalogRepository;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import dev.forgex.core.resolver.Resolver.ResolutionOutcome;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The assistant bridge (V3.1, ADR-045): grounds the model in a compact catalog summary, returns
 * the parsed suggestion together with a dry-run resolver outcome, and audits metadata only (no
 * requirements text). The resolver stays authoritative: the caller still submits a
 * user-confirmed {@code ProjectSpec} through the ordinary resolve endpoint to get a plan.
 */
public class AiAssistantService {

    private static final int MAX_PROVIDERS_IN_SUMMARY = 100;

    private final AiEndpointService endpointService;
    private final AiAssistantAdapter adapter;
    private final CompatibilityCatalogRepository catalogRepository;
    private final CapabilityDefinitionRepository capabilityRepository;
    private final ProviderPackageRepository providerRepository;
    private final Resolver resolver;
    private final dev.forgex.core.audit.AuditEventRepository auditRepository;
    private final dev.forgex.common.id.IdGenerator idGenerator;
    private final java.time.Clock clock;

    public AiAssistantService(
            AiEndpointService endpointService,
            AiAssistantAdapter adapter,
            CompatibilityCatalogRepository catalogRepository,
            CapabilityDefinitionRepository capabilityRepository,
            ProviderPackageRepository providerRepository,
            Resolver resolver,
            dev.forgex.core.audit.AuditEventRepository auditRepository,
            dev.forgex.common.id.IdGenerator idGenerator,
            java.time.Clock clock) {
        this.endpointService = endpointService;
        this.adapter = adapter;
        this.catalogRepository = catalogRepository;
        this.capabilityRepository = capabilityRepository;
        this.providerRepository = providerRepository;
        this.resolver = resolver;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    /** What one propose call records in the audit log — never the requirements text. */
    public record ProposalMetadata(String endpointId, String model, String promptVersion, String promptHash) {}

    public record Proposal(AiSuggestion suggestion, ProposalMetadata metadata, ResolutionOutcome resolverOutcome) {}

    /** What one explain call records in the audit log — plan hash, not plan content. */
    public record ExplainMetadata(String endpointId, String model, String promptVersion, String planHash) {}

    public record Explanation(String explanation, ExplainMetadata metadata) {}

    /** Proposes a design for the requirements and validates it with a dry-run resolve. */
    public Proposal propose(String requirements, String actor, String traceId) {
        AiEndpoint endpoint = endpointService.list().stream()
                .findFirst()
                .orElseThrow(
                        () -> new ForgeXException(ApiErrorCode.AI_NOT_CONFIGURED, "No AI endpoint is configured."));
        AiSuggestion suggestion = adapter.propose(endpoint, catalogSummary(), requirements);
        ResolutionOutcome outcome = dryRun(suggestion);
        ProposalMetadata metadata = new ProposalMetadata(
                endpoint.id(),
                endpoint.model(),
                endpoint.promptVersion(),
                Sha256.hex(requirements == null ? "" : requirements));
        audit(actor, traceId, endpoint, metadata, outcome);
        return new Proposal(suggestion, metadata, outcome);
    }

    /**
     * Explains a resolved plan (V3.1): the spec is resolved by this service itself — the caller
     * cannot feed forged resolver output to the model — and only a compact, derived summary is
     * sent. Display-only; nothing is persisted. Audited with the plan hash, not the plan content.
     */
    public Explanation explain(dev.forgex.core.resolver.ProjectSpec spec, String actor, String traceId) {
        AiEndpoint endpoint = endpointService.list().stream()
                .findFirst()
                .orElseThrow(
                        () -> new ForgeXException(ApiErrorCode.AI_NOT_CONFIGURED, "No AI endpoint is configured."));
        ResolutionOutcome outcome = resolver.resolve(spec, false);
        String explanation = adapter.explain(endpoint, planSummary(outcome));
        ExplainMetadata metadata = new ExplainMetadata(
                endpoint.id(),
                endpoint.model(),
                endpoint.promptVersion(),
                outcome.plan() == null
                        ? "blocked"
                        : outcome.plan().path("planHash").asText("blocked"));
        auditRepository.append(new dev.forgex.core.audit.AuditEvent(
                idGenerator.generate(),
                "assistant.explain",
                actor == null || actor.isBlank() ? "local-operator" : actor,
                "assistant",
                metadata.endpointId(),
                Json.toJson(java.util.Map.of(
                        "endpointId",
                        metadata.endpointId(),
                        "model",
                        metadata.model(),
                        "promptVersion",
                        metadata.promptVersion(),
                        "planHash",
                        metadata.planHash(),
                        "outcome",
                        outcome.isBlocked() ? "blocked" : outcome.status())),
                traceId,
                clock.instant()));
        return new Explanation(explanation, metadata);
    }

    /** Compact derived summary: what the resolver decided, not user-supplied prose. */
    private static String planSummary(ResolutionOutcome outcome) {
        StringBuilder summary = new StringBuilder();
        summary.append("STATUS: ")
                .append(outcome.isBlocked() ? "blocked" : outcome.status())
                .append('\n');
        if (outcome.template() != null) {
            summary.append("TEMPLATE: ")
                    .append(outcome.template().packageId())
                    .append('@')
                    .append(outcome.template().version())
                    .append('\n');
        }
        if (outcome.plan() != null) {
            summary.append("CAPABILITIES:\n");
            for (JsonNode capability : outcome.plan().path("capabilities")) {
                summary.append("- ")
                        .append(capability.path("capability").asText())
                        .append(" (")
                        .append(capability.path("providedBy").asText())
                        .append(
                                capability.hasNonNull("provider")
                                        ? ": "
                                                + capability
                                                        .path("provider")
                                                        .path("packageId")
                                                        .asText()
                                        : "")
                        .append(")\n");
            }
            summary.append("FILES: ")
                    .append(outcome.plan().path("files").size())
                    .append('\n');
        }
        summary.append("DEPENDENCIES (").append(outcome.dependencies().size()).append("):\n");
        outcome.dependencies().stream()
                .limit(40)
                .forEach(dependency -> summary.append("- ")
                        .append(dependency.groupId())
                        .append(':')
                        .append(dependency.artifactId())
                        .append(':')
                        .append(dependency.version())
                        .append('\n'));
        summary.append("DIAGNOSTICS:\n");
        outcome.diagnostics()
                .forEach(diagnostic -> summary.append("- [")
                        .append(diagnostic.severity())
                        .append("] ")
                        .append(diagnostic.code())
                        .append(": ")
                        .append(diagnostic.message())
                        .append('\n'));
        return summary.toString();
    }

    /** Builds a draft spec from the suggestion and resolves it without persisting a plan. */
    private ResolutionOutcome dryRun(AiSuggestion suggestion) {
        CompatibilityCatalog catalog = activeCatalog();
        if (catalog.projectFamily(suggestion.familyId()).isEmpty()) {
            throw new ForgeXException(
                    ApiErrorCode.AI_SUGGESTION_MALFORMED,
                    "The suggested project family '" + suggestion.familyId() + "' is not in the catalog.");
        }
        List<ProjectSpec.CapabilitySelection> selections = new ArrayList<>();
        for (AiSuggestion.Pick pick : suggestion.capabilities()) {
            if (capabilityRepository.findById(pick.capabilityId()).isEmpty()) {
                throw new ForgeXException(
                        ApiErrorCode.AI_SUGGESTION_MALFORMED,
                        "The suggested capability '" + pick.capabilityId() + "' is not in the catalog.");
            }
            if (pick.providerId() != null) {
                selections.add(new ProjectSpec.CapabilitySelection(
                        pick.capabilityId(),
                        "primary",
                        pick.providerId(),
                        pick.versionRange(),
                        Json.mapper().createObjectNode()));
            }
        }
        ProjectSpec spec = new ProjectSpec(
                catalog.projectFamily(suggestion.familyId()).orElseThrow().templateId(),
                catalog.projectFamily(suggestion.familyId()).orElseThrow().templateVersion(),
                "ai.draft",
                "ai-proposal",
                "AI Proposal (draft)",
                suggestion.notes(),
                "com.acme.aiproposal",
                "0.1.0",
                "21",
                catalog.projectFamily(suggestion.familyId()).orElseThrow().buildSystem(),
                null,
                selections,
                Json.mapper().createObjectNode(),
                null,
                true,
                List.of());
        return resolver.resolve(spec, false);
    }

    /** Compact, bounded catalog summary for grounding: families, capabilities and providers. */
    private String catalogSummary() {
        CompatibilityCatalog catalog = activeCatalog();
        StringBuilder summary = new StringBuilder();
        summary.append("FAMILIES (id | buildSystem | status | template):\n");
        catalog.projectFamilies().values().stream()
                .sorted(java.util.Comparator.comparing(CompatibilityCatalog.ProjectFamily::id))
                .forEach(family -> summary.append(family.id())
                        .append(" | ")
                        .append(family.buildSystem())
                        .append(" | ")
                        .append(family.status())
                        .append(" | ")
                        .append(family.templateId())
                        .append('\n'));
        summary.append("CAPABILITIES (id | selection rules | standard features):\n");
        for (CapabilityDefinition definition : capabilityRepository.findAll()) {
            summary.append(definition.id())
                    .append(" | ")
                    .append(definition.singlePrimary() ? "one primary" : "multiple primary")
                    .append(definition.allowSupporting() ? ", supporting allowed" : "")
                    .append(" | ")
                    .append(String.join(",", definition.standardFeatures()))
                    .append('\n');
        }
        summary.append("PROVIDERS (id | version | capabilities | families | license):\n");
        int count = 0;
        for (String packageId : providerRepository
                .listPackageIds(
                        new dev.forgex.core.shared.PageRequest(1, MAX_PROVIDERS_IN_SUMMARY), null, null, null, true)
                .items()) {
            Optional<dev.forgex.core.packages.ProviderPackageRecord> enabled =
                    providerRepository.listVersions(packageId).stream()
                            .filter(record ->
                                    record.lifecycleStatus() == dev.forgex.core.packages.LifecycleStatus.ENABLED)
                            .findFirst();
            if (enabled.isEmpty()) {
                continue;
            }
            dev.forgex.core.packages.ProviderPackageRecord record = enabled.get();
            summary.append(record.packageId())
                    .append(" | ")
                    .append(record.version())
                    .append(" | ")
                    .append(record.capabilitiesJson().replace('"', ' '))
                    .append(" | ")
                    .append(familyScoping(record.manifestJson()))
                    .append(" | ")
                    .append(record.license())
                    .append('\n');
            if (++count >= MAX_PROVIDERS_IN_SUMMARY) {
                break;
            }
        }
        return summary.toString();
    }

    private static String familyScoping(String manifestJson) {
        JsonNode families = Json.parseJson(manifestJson).path("compatibility").path("projectFamilies");
        if (!families.isArray() || families.isEmpty()) {
            return "*";
        }
        List<String> ids = new ArrayList<>();
        families.forEach(family -> ids.add(family.asText()));
        return String.join(",", ids);
    }

    private CompatibilityCatalog activeCatalog() {
        return catalogRepository
                .findActive()
                .map(stored ->
                        dev.forgex.core.catalog.CatalogParsers.parseCompatibility(Json.parseJson(stored.contentJson())))
                .orElseThrow(() ->
                        new ForgeXException(ApiErrorCode.INTERNAL_ERROR, "No active compatibility catalog is loaded."));
    }

    private void audit(
            String actor, String traceId, AiEndpoint endpoint, ProposalMetadata metadata, ResolutionOutcome outcome) {
        auditRepository.append(new dev.forgex.core.audit.AuditEvent(
                idGenerator.generate(),
                "assistant.proposal",
                actor == null || actor.isBlank() ? "local-operator" : actor,
                "assistant",
                metadata.endpointId(),
                Json.toJson(java.util.Map.of(
                        "endpointId",
                        metadata.endpointId(),
                        "model",
                        metadata.model(),
                        "promptVersion",
                        metadata.promptVersion(),
                        "promptHash",
                        metadata.promptHash(),
                        "outcome",
                        outcome.isBlocked() ? "blocked" : outcome.status())),
                traceId,
                clock.instant()));
    }
}
