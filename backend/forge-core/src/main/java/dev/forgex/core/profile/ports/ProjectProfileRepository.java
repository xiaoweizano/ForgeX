package dev.forgex.core.profile.ports;

import dev.forgex.core.profile.ProjectProfile;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import java.util.Optional;

/** Persistence port for saved project profiles. */
public interface ProjectProfileRepository {

    void insert(ProjectProfile profile);

    void update(ProjectProfile profile);

    Optional<ProjectProfile> findById(String id);

    boolean existsByName(String name);

    Page<ProjectProfile> list(PageRequest request);

    boolean deleteById(String id);
}
