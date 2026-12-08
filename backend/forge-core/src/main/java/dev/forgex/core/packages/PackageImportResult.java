package dev.forgex.core.packages;

import dev.forgex.core.validator.PackageValidationReport;
import java.util.Objects;

/** Outcome of an import: the installed (or pre-existing) record plus its diagnostics. */
public record PackageImportResult(InstalledPackageRecord record, PackageValidationReport report, boolean idempotent) {

    public PackageImportResult {
        Objects.requireNonNull(record, "record");
        Objects.requireNonNull(report, "report");
    }
}
