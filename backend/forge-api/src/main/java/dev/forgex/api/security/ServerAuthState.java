package dev.forgex.api.security;

import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Component;

/**
 * Whether server-mode authentication is active for this process (ADR-026). Decided at startup:
 * enabled when credentials are configured (bootstrap or explicit) or accounts already exist in the
 * database; otherwise the server keeps failing closed with {@code SERVER_MODE_NOT_READY}. Local
 * mode ignores this state.
 */
@Component
public class ServerAuthState {

    private final AtomicBoolean enabled = new AtomicBoolean(false);

    public boolean isEnabled() {
        return enabled.get();
    }

    public void setEnabled(boolean value) {
        enabled.set(value);
    }
}
