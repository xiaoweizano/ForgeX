package dev.forgex.core.generation.ports;

import dev.forgex.core.generation.GeneratedArtifactRecord;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Persistence port for generated ZIP artifacts. */
public interface GeneratedArtifactRepository {

    void insert(GeneratedArtifactRecord record);

    Optional<GeneratedArtifactRecord> findPrimaryByJob(String jobId);

    /** Artifacts whose retention window has ended (oldest first), capped for batch processing. */
    List<GeneratedArtifactRecord> findExpiredBefore(Instant cutoff, int limit);

    boolean deleteById(String id);
}
