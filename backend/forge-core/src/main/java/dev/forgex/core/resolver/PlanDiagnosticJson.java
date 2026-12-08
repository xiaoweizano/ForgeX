package dev.forgex.core.resolver;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.forgex.core.packages.Json;
import java.util.List;

/** JSON (de)serialization helpers for resolver diagnostics. */
public final class PlanDiagnosticJson {

    private PlanDiagnosticJson() {}

    public static String toJson(List<PlanDiagnostic> diagnostics) {
        ArrayNode array = Json.mapper().createArrayNode();
        for (PlanDiagnostic diagnostic : diagnostics) {
            ObjectNode node = array.addObject();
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
        return array.toString();
    }

    public static String firstCode(List<PlanDiagnostic> diagnostics) {
        return diagnostics.isEmpty() ? "GENERATION_BLOCKED" : diagnostics.get(0).code();
    }

    public static String firstMessage(List<PlanDiagnostic> diagnostics) {
        return diagnostics.isEmpty()
                ? "Generation is blocked."
                : diagnostics.get(0).message();
    }
}
