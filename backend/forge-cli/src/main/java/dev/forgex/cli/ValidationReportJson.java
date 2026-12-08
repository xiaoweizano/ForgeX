package dev.forgex.cli;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.validator.PackageValidationReport;
import dev.forgex.core.validator.ValidationDiagnostic;

/** Machine-readable validation report for CI use. */
final class ValidationReportJson {

    private static final ObjectMapper MAPPER = Json.mapper();

    private ValidationReportJson() {}

    static String render(PackageType type, String input, PackageValidationReport report) {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("type", type.apiName());
        root.put("input", input);
        root.put("valid", !report.hasErrors());
        ArrayNode diagnostics = root.putArray("diagnostics");
        for (ValidationDiagnostic diagnostic : report.diagnostics()) {
            ObjectNode node = diagnostics.addObject();
            node.put("code", diagnostic.code());
            node.put("severity", diagnostic.severity().name().toLowerCase(java.util.Locale.ROOT));
            if (diagnostic.field() != null) {
                node.put("field", diagnostic.field());
            }
            node.put("message", diagnostic.message());
            if (diagnostic.remediation() != null) {
                node.put("remediation", diagnostic.remediation());
            }
        }
        try {
            return MAPPER.writeValueAsString(root);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize the validation report", e);
        }
    }
}
