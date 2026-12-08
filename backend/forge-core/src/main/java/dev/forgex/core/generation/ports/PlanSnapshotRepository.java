package dev.forgex.core.generation.ports;

import dev.forgex.core.generation.PlanSnapshotRecord;
import java.util.Optional;

/** Persistence port for immutable plan snapshots. */
public interface PlanSnapshotRepository {

    void insert(PlanSnapshotRecord record);

    Optional<PlanSnapshotRecord> findByJobId(String jobId);
}
