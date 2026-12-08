package dev.forgex.core.validator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.forgex.core.packages.Json;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** JSON (de)serialization of validation reports persisted with package rows. */
public final class ValidationReportJson {

    private ValidationReportJson() {}

    public static String toJson(PackageValidationReport report, Instant validatedAt) {
        ObjectNode root = Json.mapper().createObjectNode();
        root.put("validatedAt", validatedAt.toString());
        ArrayNode diagnostics = root.putArray("diagnostics");
        for (ValidationDiagnostic diagnostic : report.diagnostics()) {
            ObjectNode node = diagnostics.addObject();
            node.put("code", diagnostic.code());
            node.put("severity", diagnostic.severity().name());
            if (diagnostic.field() != null) {
                node.put("field", diagnostic.field());
            }
            node.put("message", diagnostic.message());
            if (diagnostic.remediation() != null) {
                node.put("remediation", diagnostic.remediation());
            }
        }
        return Json.toJson(root);
    }

    public static List<ValidationDiagnostic> parse(String reportJson) {
        List<ValidationDiagnostic> diagnostics = new ArrayList<>();
        if (reportJson == null || reportJson.isBlank()) {
            return List.of();
        }
        JsonNode root = Json.parseJson(reportJson);
        JsonNode array = root.get("diagnostics");
        if (!(array instanceof ArrayNode nodes)) {
            return List.of();
        }
        for (JsonNode node : nodes) {
            ValidationSeverity severity = switch (node.path("severity").asText("ERROR")) {
                case "WARNING" -> ValidationSeverity.WARNING;
                case "INFO" -> ValidationSeverity.INFO;
                default -> ValidationSeverity.ERROR;
            };
            diagnostics.add(new ValidationDiagnostic(
                    node.path("code").asText("UNKNOWN"),
                    severity,
                    node.hasNonNull("field") ? node.get("field").asText() : null,
                    node.path("message").asText(),
                    node.hasNonNull("remediation") ? node.get("remediation").asText() : null));
        }
        return List.copyOf(diagnostics);
    }
}
