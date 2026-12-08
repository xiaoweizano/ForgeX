package dev.forgex.core.generation;

import java.time.Instant;
import java.util.Objects;

/** Immutable snapshot of the generation plan behind one job. */
public record PlanSnapshotRecord(
        String id,
        String jobId,
        String planJson,
        String planSha256,
        String generatorVersion,
        String catalogVersion,
        Instant createdAt) {

    public PlanSnapshotRecord {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(jobId, "jobId");
        Objects.requireNonNull(planJson, "planJson");
        Objects.requireNonNull(planSha256, "planSha256");
        Objects.requireNonNull(generatorVersion, "generatorVersion");
        Objects.requireNonNull(catalogVersion, "catalogVersion");
        Objects.requireNonNull(createdAt, "createdAt");
    }
}
