package dev.forgex.core.packages.ports;

import dev.forgex.core.packages.PackageSourceRow;
import java.util.Optional;

/** Persistence port for package provenance records. */
public interface PackageSourceRepository {

    void insert(PackageSourceRow row);

    Optional<PackageSourceRow> findByInstance(String instanceId);
}
