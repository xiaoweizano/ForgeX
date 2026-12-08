package dev.forgex.api.generation;

import com.fasterxml.jackson.databind.JsonNode;
import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.core.resolver.PlanDiagnostic;
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Synchronous resolution endpoint. No persistence; the resolver returns structured diagnostics or
 * an immutable plan preview hash (the plan itself is persisted from Sprint 5 onward).
 */
@RestController
@RequestMapping("/api/v1/generations")
@Tag(name = "Generation")
public class GenerationResolveController {

    private final Resolver resolver;
    private final ProjectSpecValidator specValidator;

    public GenerationResolveController(Resolver resolver, ProjectSpecValidator specValidator) {
        this.resolver = resolver;
        this.specValidator = specValidator;
    }

    @PostMapping("/resolve")
    @Operation(summary = "Resolve a project specification without persisting a job")
    public ApiEnvelope<ResolutionResultDto> resolve(
            @jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody ResolveRequestDto body,
            HttpServletRequest request) {
        JsonNode specNode = specValidator.validate(body.spec());
        ProjectSpec spec = ProjectSpec.parse(specNode);
        boolean allowUncataloged =
                Boolean.parseBoolean(System.getProperty("forgex.resolver.allow-uncataloged-versions", "false"));
        Resolver.ResolutionOutcome outcome = resolver.resolve(spec, allowUncataloged);
        return ApiEnvelope.ok(toDto(outcome, body.acknowledgedWarnings()), TraceContext.from(request));
    }

    public record ResolveRequestDto(JsonNode spec, List<String> acknowledgedWarnings) {}

    public record ResolutionResultDto(
            String status,
            TemplateDto template,
            String projectKind,
            String buildSystem,
            List<CapabilityDto> capabilities,
            List<DependencyDto> dependencies,
            long fileCount,
            List<DiagnosticDto> diagnostics,
            List<String> acknowledgedWarnings,
            String planHash) {}

    public record TemplateDto(String id, String version, String packageSha256, String trustLevel) {}

    public record CapabilityDto(String capability, String selection, String providedBy) {}

    public record DependencyDto(String groupId, String artifactId, String version, String scope, String catalogKey) {}

    public record DiagnosticDto(
            String code,
            String severity,
            String message,
            String impact,
            String remediation,
            List<RelatedDto> relatedSelections) {}

    public record RelatedDto(String capability, String providerId, String templateId) {}

    private ResolutionResultDto toDto(Resolver.ResolutionOutcome outcome, List<String> acknowledged) {
        List<DiagnosticDto> diagnostics =
                outcome.diagnostics().stream().map(this::toDto).toList();
        TemplateDto template = outcome.template() == null
                ? null
                : new TemplateDto(
                        outcome.template().packageId(),
                        outcome.template().version(),
                        outcome.template().manifestSha256(),
                        outcome.template().trustLevel().name());
        List<CapabilityDto> capabilities = new ArrayList<>();
        if (outcome.plan() != null) {
            outcome.plan()
                    .path("capabilities")
                    .forEach(node -> capabilities.add(new CapabilityDto(
                            node.path("capability").asText(),
                            node.path("selection").asText(),
                            node.path("providedBy").asText())));
        }
        List<DependencyDto> dependencies = outcome.dependencies().stream()
                .map(dependency -> new DependencyDto(
                        dependency.groupId(),
                        dependency.artifactId(),
                        dependency.version(),
                        dependency.scope(),
                        dependency.catalogKey()))
                .toList();
        String planHash =
                outcome.plan() == null ? null : outcome.plan().path("planHash").asText(null);
        return new ResolutionResultDto(
                outcome.status(),
                template,
                outcome.template() == null ? null : outcome.template().projectKind(),
                outcome.template() == null ? null : buildSystem(outcome),
                capabilities,
                dependencies,
                outcome.fileCount(),
                diagnostics,
                acknowledged == null ? List.of() : acknowledged,
                planHash);
    }

    private String buildSystem(Resolver.ResolutionOutcome outcome) {
        return outcome.plan() == null
                ? "maven"
                : outcome.plan().path("project").path("buildSystem").asText("maven");
    }

    private DiagnosticDto toDto(PlanDiagnostic diagnostic) {
        List<RelatedDto> related = diagnostic.relatedSelections().stream()
                .map(selection ->
                        new RelatedDto(selection.capability(), selection.providerId(), selection.templateId()))
                .toList();
        return new DiagnosticDto(
                diagnostic.code(),
                diagnostic.severity().name().toLowerCase(java.util.Locale.ROOT),
                diagnostic.message(),
                diagnostic.impact(),
                diagnostic.remediation(),
                related);
    }
}
