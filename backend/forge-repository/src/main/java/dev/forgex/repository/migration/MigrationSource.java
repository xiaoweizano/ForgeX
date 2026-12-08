package dev.forgex.repository.migration;

import dev.forgex.core.platform.DatabaseDialect;
import java.util.List;

/** Loads the migrations available for a dialect. */
@FunctionalInterface
public interface MigrationSource {

    List<Migration> load(DatabaseDialect dialect);
}
