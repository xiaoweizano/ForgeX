package dev.forgex.core.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.validator.PackageValidationReport;

/** Raised when a package fails the validation pipeline; details carry the diagnostics. */
public class PackageInvalidException extends ForgeXException {

    private final transient PackageValidationReport report;

    public PackageInvalidException(PackageValidationReport report) {
        super(ApiErrorCode.PACKAGE_INVALID, ApiErrorCode.PACKAGE_INVALID.defaultMessage(), report.diagnostics());
        this.report = report;
    }

    public PackageValidationReport report() {
        return report;
    }
}
