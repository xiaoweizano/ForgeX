package dev.forgex.core.generation;

import dev.forgex.core.generation.ports.GeneratedArtifactRepository;
import dev.forgex.core.generation.ports.GeneratedArtifactStore;
import java.time.Instant;
import java.util.List;

/**
 * Removes artifacts whose retention window has ended. Pinned artifacts are never removed. The
 * cleaner is idempotent and batched so a scheduled run can never delete an unbounded set.
 */
public class ArtifactRetentionCleaner {

    private static final int BATCH_LIMIT = 200;

    private final GeneratedArtifactRepository repository;
    private final GeneratedArtifactStore store;

    public ArtifactRetentionCleaner(GeneratedArtifactRepository repository, GeneratedArtifactStore store) {
        this.repository = repository;
        this.store = store;
    }

    /** Deletes expired, unpinned artifacts (blob first, then the row). Returns the removed count. */
    public int cleanExpired(Instant now) {
        List<GeneratedArtifactRecord> expired = repository.findExpiredBefore(now, BATCH_LIMIT);
        int removed = 0;
        for (GeneratedArtifactRecord record : expired) {
            if (record.pinned()) {
                continue;
            }
            store.delete(record.storageKey());
            repository.deleteById(record.id());
            removed++;
        }
        return removed;
    }
}
