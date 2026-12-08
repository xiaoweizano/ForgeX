package dev.forgex.core.platform;

/** Port for database connectivity and schema diagnostics. */
@FunctionalInterface
public interface DatabaseDiagnosticsPort {

    DatabaseDiagnostics diagnose();
}
