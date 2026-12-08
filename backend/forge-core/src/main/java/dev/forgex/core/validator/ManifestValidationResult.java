package dev.forgex.core.validator;

import com.fasterxml.jackson.databind.JsonNode;

/** Manifest plus diagnostics from validating one archive. */
public record ManifestValidationResult(PackageValidationReport report, JsonNode manifest) {

    public boolean hasErrors() {
        return report.hasErrors();
    }
}
