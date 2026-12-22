package dev.forgex.api.assistant;

import dev.forgex.api.web.ApiEnvelope;
import dev.forgex.api.web.TraceContext;
import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.assistant.AiAssistantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The assistant propose endpoint (V3.1, ADR-045): requirements in, a schema-validated suggestion
 * plus a dry-run resolver outcome out. The suggestion is advice — the caller still submits a
 * user-confirmed spec through the ordinary resolve endpoint. The audit log records metadata and a
 * prompt hash only; the requirements text is never persisted.
 */
@RestController
@RequestMapping("/api/v1/assistant")
@Tag(name = "Assistant")
public class AssistantController {

    /** Requirements intake body; plain text, hard-capped by the adapter. */
    public record ProposeRequest(String requirements) {}

    /** Explain body: the same spec shape the generations resolve endpoint takes. */
    public record ExplainRequest(java.util.Map<String, Object> spec) {}

    /** Resolver verdict about the suggestion (statuses as in the generations API). */
    public record Verdict(String status, java.util.List<String> diagnosticCodes) {}

    public record ProposalResponse(Object suggestion, Verdict verdict, AiAssistantService.ProposalMetadata metadata) {}

    public record ExplainResponse(String explanation, AiAssistantService.ExplainMetadata metadata) {}

    private final AiAssistantService assistantService;

    public AssistantController(AiAssistantService assistantService) {
        this.assistantService = assistantService;
    }

    @PostMapping("/propose")
    @Operation(
            summary = "Propose a project design from natural-language requirements",
            description = "Grounded in the active catalog, validated by a dry-run resolve. Requires a"
                    + " configured AI endpoint; the requirements text is sent to that endpoint and is"
                    + " never stored by ForgeX (the audit records a prompt hash only).")
    public ApiEnvelope<ProposalResponse> propose(
            @RequestBody(required = false) ProposeRequest body, HttpServletRequest request) {
        if (body == null || body.requirements() == null || body.requirements().isBlank()) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A non-empty requirements text is required.");
        }
        var proposal = assistantService.propose(body.requirements(), actor(request), TraceContext.from(request));
        var verdict = new Verdict(
                proposal.resolverOutcome().isBlocked()
                        ? "blocked"
                        : proposal.resolverOutcome().status(),
                proposal.resolverOutcome().diagnostics().stream()
                        .map(dev.forgex.core.resolver.PlanDiagnostic::code)
                        .toList());
        return ApiEnvelope.ok(
                new ProposalResponse(proposal.suggestion(), verdict, proposal.metadata()), TraceContext.from(request));
    }

    @PostMapping("/explain")
    @Operation(
            summary = "Explain a resolved generation plan in plain language",
            description = "The spec is re-resolved server-side (the caller cannot feed forged resolver output"
                    + " to the model) and only a derived summary is sent to the configured AI endpoint."
                    + " Display-only: nothing is stored, and the audit records the plan hash only.")
    public ApiEnvelope<ExplainResponse> explain(
            @RequestBody(required = false) ExplainRequest body, HttpServletRequest request) {
        if (body == null || body.spec() == null || body.spec().isEmpty()) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A project spec is required.");
        }
        dev.forgex.core.resolver.ProjectSpec spec = dev.forgex.core.resolver.ProjectSpec.parse(
                dev.forgex.core.packages.Json.mapper().valueToTree(body.spec()));
        var explanation = assistantService.explain(spec, actor(request), TraceContext.from(request));
        return ApiEnvelope.ok(
                new ExplainResponse(explanation.explanation(), explanation.metadata()), TraceContext.from(request));
    }

    private static String actor(HttpServletRequest request) {
        Object value = request.getAttribute("forgex.auth.username");
        return value == null ? "local-operator" : value.toString();
    }
}
