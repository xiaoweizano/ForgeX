package dev.forgex.core.packages;

import dev.forgex.core.validator.PackageValidationReport;
import java.util.Objects;

/**
 * Outcome of an import: the installed (or pre-existing) record plus its diagnostics and the
 * signature evaluation of the imported archive.
 */
public record PackageImportResult(
        InstalledPackageRecord record,
        PackageValidationReport report,
        boolean idempotent,
        PackageSignatureInfo signature) {

    public PackageImportResult {
        Objects.requireNonNull(record, "record");
        Objects.requireNonNull(report, "report");
        if (signature == null) {
            signature = PackageSignatureInfo.NONE;
        }
    }

    /** Convenience constructor for callers without signature context. */
    public PackageImportResult(InstalledPackageRecord record, PackageValidationReport report, boolean idempotent) {
        this(record, report, idempotent, PackageSignatureInfo.NONE);
    }
}
