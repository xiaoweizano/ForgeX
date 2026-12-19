package dev.forgex.app.config;

import dev.forgex.api.config.ForgeXSecurityProperties;
import dev.forgex.api.security.ServerAuthState;
import dev.forgex.core.platform.PlatformMetadata;
import dev.forgex.core.platform.RuntimeMode;
import dev.forgex.core.users.UserService;
import dev.forgex.repository.migration.MigrationResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Emits startup diagnostics, bootstraps the first server-mode administrator from the legacy
 * single-admin configuration (ADR-026) and decides whether server-mode authentication is active.
 */
@Component
public class StartupListener {

    private static final Logger log = LoggerFactory.getLogger(StartupListener.class);

    private final PlatformMetadata metadata;
    private final ForgeXSecurityProperties securityProperties;
    private final UserService userService;
    private final ServerAuthState authState;

    @SuppressWarnings("unused")
    private final MigrationResult migrations; // constructor dependency guarantees schema readiness

    public StartupListener(
            PlatformMetadata metadata,
            ForgeXSecurityProperties securityProperties,
            UserService userService,
            ServerAuthState authState,
            MigrationResult migrations) {
        this.metadata = metadata;
        this.securityProperties = securityProperties;
        this.userService = userService;
        this.authState = authState;
        this.migrations = migrations;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        log.info(
                "ForgeX {} started in {} mode; catalog={}, manifestSchema={}, buildVerification={}",
                metadata.platformVersion(),
                metadata.runtimeMode().apiName(),
                metadata.catalogVersion(),
                metadata.manifestSchemaVersion(),
                metadata.buildVerificationIsolation().apiName());
        if (metadata.runtimeMode() != RuntimeMode.SERVER) {
            return;
        }
        if (securityProperties.isAllowUnauthenticatedServerMode()) {
            log.warn("Server mode authentication is explicitly disabled"
                    + " (forgex.security.allow-unauthenticated-server-mode) — local experiments only.");
            return;
        }
        boolean bootstrapped = userService.ensureBootstrapAdmin(
                securityProperties.getAdminUsername(), securityProperties.getAdminPasswordHash());
        if (bootstrapped) {
            log.info(
                    "Created the bootstrap administrator '{}' from forgex.security.admin-*"
                            + " (the database is authoritative from now on).",
                    securityProperties.getAdminUsername());
        }
        boolean enabled = securityProperties.authenticationConfigured()
                || !userService.list().isEmpty();
        authState.setEnabled(enabled);
        if (enabled) {
            log.info("Server-mode authentication is active.");
        } else {
            log.warn("Server mode is fail-closed: only /api/v1/system/health is reachable until an"
                    + " administrator is configured (forgex.security.admin-password-hash or an existing"
                    + " account).");
        }
    }
}
