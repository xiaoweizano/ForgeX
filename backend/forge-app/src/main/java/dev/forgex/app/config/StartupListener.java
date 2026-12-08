package dev.forgex.app.config;

import dev.forgex.api.config.ForgeXSecurityProperties;
import dev.forgex.core.platform.PlatformMetadata;
import dev.forgex.core.platform.RuntimeMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Emits startup diagnostics and the server-mode fail-closed warning. */
@Component
public class StartupListener {

    private static final Logger log = LoggerFactory.getLogger(StartupListener.class);

    private final PlatformMetadata metadata;
    private final ForgeXSecurityProperties securityProperties;

    public StartupListener(PlatformMetadata metadata, ForgeXSecurityProperties securityProperties) {
        this.metadata = metadata;
        this.securityProperties = securityProperties;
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
        if (metadata.runtimeMode() == RuntimeMode.SERVER && !securityProperties.isAllowUnauthenticatedServerMode()) {
            log.warn("Server mode is fail-closed: only /api/v1/system/health is reachable until"
                    + " authentication is implemented.");
        }
    }
}
