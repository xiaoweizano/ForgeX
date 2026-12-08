package dev.forgex.core.generation;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.generation.ports.GeneratedArtifactRepository;
import dev.forgex.core.generation.ports.GeneratedArtifactStore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Unit tests for the scheduled artifact retention cleaner. */
class ArtifactRetentionCleanerTest {

    private static final Instant NOW = Instant.parse("2026-12-08T00:00:00Z");

    @Test
    void removesExpiredUnpinnedArtifactsBlobThenRow() {
        Map<String, byte[]> blobs = new HashMap<>();
        blobs.put("artifacts/expired.zip", "old".getBytes());
        blobs.put("artifacts/fresh.zip", "new".getBytes());
        List<GeneratedArtifactRecord> rows = new ArrayList<>(List.of(
                new GeneratedArtifactRecord(
                        "01A",
                        "01J",
                        "old.zip",
                        "artifacts/expired.zip",
                        "aa",
                        3,
                        NOW.minusSeconds(60),
                        false,
                        NOW.minusSeconds(3600)),
                new GeneratedArtifactRecord(
                        "01B", "01K", "fresh.zip", "artifacts/fresh.zip", "bb", 4, NOW.plusSeconds(3600), false, NOW)));
        InMemoryRepository repository = new InMemoryRepository(rows);
        InMemoryStore store = new InMemoryStore(blobs);
        ArtifactRetentionCleaner cleaner = new ArtifactRetentionCleaner(repository, store);

        int removed = cleaner.cleanExpired(NOW);

        assertThat(removed).isEqualTo(1);
        assertThat(blobs).doesNotContainKey("artifacts/expired.zip");
        assertThat(blobs).containsKey("artifacts/fresh.zip");
        assertThat(rows).extracting(GeneratedArtifactRecord::id).containsExactly("01B");
    }

    @Test
    void pinnedArtifactsAreNeverRemoved() {
        List<GeneratedArtifactRecord> rows = new ArrayList<>(List.of(new GeneratedArtifactRecord(
                "01A", "01J", "pinned.zip", "artifacts/pinned.zip", "aa", 3, NOW.minusSeconds(60), true, NOW)));
        InMemoryRepository repository = new InMemoryRepository(rows);
        Map<String, byte[]> blobs = new HashMap<>();
        blobs.put("artifacts/pinned.zip", "keep".getBytes());
        ArtifactRetentionCleaner cleaner = new ArtifactRetentionCleaner(repository, new InMemoryStore(blobs));

        int removed = cleaner.cleanExpired(NOW);

        assertThat(removed).isZero();
        assertThat(blobs).containsKey("artifacts/pinned.zip");
        assertThat(rows).hasSize(1);
    }

    private static final class InMemoryRepository implements GeneratedArtifactRepository {

        private final List<GeneratedArtifactRecord> rows;

        InMemoryRepository(List<GeneratedArtifactRecord> rows) {
            this.rows = rows;
        }

        @Override
        public void insert(GeneratedArtifactRecord record) {
            rows.add(record);
        }

        @Override
        public Optional<GeneratedArtifactRecord> findPrimaryByJob(String jobId) {
            return rows.stream().filter(record -> record.jobId().equals(jobId)).findFirst();
        }

        @Override
        public List<GeneratedArtifactRecord> findExpiredBefore(Instant cutoff, int limit) {
            return rows.stream()
                    .filter(record -> record.expiresAt().isBefore(cutoff))
                    .limit(limit)
                    .toList();
        }

        @Override
        public boolean deleteById(String id) {
            return rows.removeIf(record -> record.id().equals(id));
        }
    }

    private static final class InMemoryStore implements GeneratedArtifactStore {

        private final Map<String, byte[]> blobs;

        InMemoryStore(Map<String, byte[]> blobs) {
            this.blobs = blobs;
        }

        @Override
        public String store(byte[] content, String fileNameExtension) {
            String key = "artifacts/generated." + fileNameExtension;
            blobs.put(key, content);
            return key;
        }

        @Override
        public byte[] read(String storageKey) {
            return blobs.get(storageKey);
        }

        @Override
        public void delete(String storageKey) {
            blobs.remove(storageKey);
        }
    }
}
