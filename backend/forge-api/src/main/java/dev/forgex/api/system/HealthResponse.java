package dev.forgex.api.system;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** Health snapshot returned by {@code GET /api/v1/system/health}. */
public record HealthResponse(
        String status,
        String version,
        String runtimeMode,
        Instant startedAt,
        long uptimeSeconds,
        List<HealthCheck> checks) {

    public HealthResponse {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(runtimeMode, "runtimeMode");
        Objects.requireNonNull(startedAt, "startedAt");
        checks = List.copyOf(Objects.requireNonNull(checks, "checks"));
    }

    /** One dependency check. Detail must not contain paths, SQL or secrets. */
    public record HealthCheck(String name, String status, String detail) {

        public HealthCheck {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(status, "status");
        }
    }
}
