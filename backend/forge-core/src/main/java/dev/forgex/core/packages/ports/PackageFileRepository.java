package dev.forgex.core.packages.ports;

import dev.forgex.core.packages.PackageType;
import dev.forgex.core.validator.PackageFileEntry;
import java.util.List;

/** Persistence port for per-file integrity inventories of installed package versions. */
public interface PackageFileRepository {

    void replaceForInstance(String instanceId, PackageType type, List<PackageFileEntry> files);

    List<PackageFileEntry> findByInstance(String instanceId);
}
