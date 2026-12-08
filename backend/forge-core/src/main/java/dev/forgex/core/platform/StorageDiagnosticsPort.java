package dev.forgex.core.platform;

/** Port for storage health and usage diagnostics. */
@FunctionalInterface
public interface StorageDiagnosticsPort {

    StorageDiagnostics diagnose();
}
