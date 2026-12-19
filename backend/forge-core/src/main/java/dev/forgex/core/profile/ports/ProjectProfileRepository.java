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

    /** Page of profiles restricted to one owner; {@code ownerId == null} means all profiles. */
    Page<ProjectProfile> list(PageRequest request, String ownerId);

    /**
     * Page of profiles visible to one user (V2.0 sharing): their own profiles plus every shared
     * profile; {@code ownerId == null} means all profiles.
     */
    Page<ProjectProfile> listVisible(PageRequest request, String ownerId);

    boolean deleteById(String id);
}
