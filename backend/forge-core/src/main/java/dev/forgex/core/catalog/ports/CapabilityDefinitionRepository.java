package dev.forgex.core.catalog.ports;

import dev.forgex.core.catalog.CapabilityDefinition;
import java.util.List;
import java.util.Optional;

/** Persistence port for capability definitions seeded from the official catalog. */
public interface CapabilityDefinitionRepository {

    /** Inserts the definition for its (id, catalogVersion) when absent. Returns true when inserted. */
    boolean insertIfAbsent(CapabilityDefinition definition);

    List<CapabilityDefinition> findAll();

    Optional<CapabilityDefinition> findById(String id);
}
