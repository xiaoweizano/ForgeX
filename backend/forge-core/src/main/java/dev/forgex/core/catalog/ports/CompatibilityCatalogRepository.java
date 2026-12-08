package dev.forgex.core.catalog.ports;

import java.util.Optional;

/** Persistence port for immutable compatibility catalog snapshots. */
public interface CompatibilityCatalogRepository {

    record StoredCatalog(String version, String contentJson, String sha256, boolean active) {}

    Optional<StoredCatalog> findActive();

    Optional<StoredCatalog> findByVersion(String version);

    /**
     * Publishes a catalog snapshot: inserts the version row (no-op when the version exists) and
     * moves the ACTIVE flag to it when it is newer than the currently active one.
     *
     * @return true when this call activated the published version
     */
    boolean publish(String version, String contentJson, String sha256, long insertedAtEpochMillis);
}
