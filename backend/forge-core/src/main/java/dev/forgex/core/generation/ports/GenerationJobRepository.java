package dev.forgex.core.generation.ports;

import dev.forgex.core.generation.GenerationJobRecord;
import dev.forgex.core.generation.GenerationJobStatus;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import java.time.Instant;
import java.util.Optional;

/** Persistence port for generation jobs. */
public interface GenerationJobRepository {

    void insert(GenerationJobRecord record);

    Optional<GenerationJobRecord> findById(String id);

    Optional<GenerationJobRecord> findByClientRequestId(String clientRequestId);

    /**
     * History list filtered by status, the requesting account (exact match) and a free-text query
     * matching (case-insensitively) the artifactId, groupId, template id or client request id;
     * blank filters are ignored.
     */
    Page<GenerationJobRecord> list(PageRequest request, GenerationJobStatus status, String q, String actor);

    /** Immutable fields after insert are updated exclusively through these transition methods. */
    void markStatus(String id, GenerationJobStatus status, Instant at);

    void linkTemplateVersion(String id, String version, Instant at);

    void markPlanned(String id, String planSnapshotId, Instant at);

    void markCompleted(String id, String reportStorageKey, Instant at);

    void markBlocked(String id, String errorCode, String errorMessage, String diagnosticsJson, Instant at);

    void markFailed(String id, String errorCode, String errorMessage, Instant at);
}
