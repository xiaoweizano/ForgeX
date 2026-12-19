package dev.forgex.core.profile;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.hash.Sha256;
import dev.forgex.core.profile.ports.ProjectProfileRepository;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import java.time.Clock;
import java.time.Instant;

/**
 * Saved wizard profiles: named, validated project specifications that can be loaded back into the
 * wizard. Profile names are unique (checked per write; the V1 schema keeps this an application
 * rule); specifications are validated before they reach this service.
 */
public class ProjectProfileService {

    private static final int MAX_NAME_LENGTH = 200;

    private final ProjectProfileRepository repository;
    private final dev.forgex.common.id.IdGenerator idGenerator;
    private final Clock clock;

    public ProjectProfileService(
            ProjectProfileRepository repository, dev.forgex.common.id.IdGenerator idGenerator, Clock clock) {
        this.repository = repository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    public ProjectProfile create(String name, String specJson) {
        return create(name, specJson, null);
    }

    /** Creates a profile owned by {@code ownerId} (ADR-026); null keeps the local-mode unowned draft. */
    public ProjectProfile create(String name, String specJson, String ownerId) {
        String normalizedName = normalizeName(name);
        requireAvailableName(normalizedName, null);
        Instant now = clock.instant();
        ProjectProfile profile = new ProjectProfile(
                idGenerator.generate(), normalizedName, specJson, Sha256.hex(specJson), now, now, ownerId);
        repository.insert(profile);
        return profile;
    }

    public ProjectProfile update(String id, String name, String specJson) {
        ProjectProfile existing = repository.findById(id).orElseThrow(() -> notFound(id));
        String normalizedName = normalizeName(name);
        requireAvailableName(normalizedName, existing);
        Instant now = clock.instant();
        ProjectProfile updated = new ProjectProfile(
                existing.id(),
                normalizedName,
                specJson,
                Sha256.hex(specJson),
                existing.createdAt(),
                now,
                existing.ownerId());
        repository.update(updated);
        return updated;
    }

    /**
     * Throws NOT_FOUND when the profile is neither the user's own nor shared; administrators see
     * all (ADR-026 sharing).
     */
    public ProjectProfile findByIdForUser(String id, String userId, boolean admin) {
        ProjectProfile profile = findById(id);
        if (admin || profile.shared()) {
            return profile;
        }
        if (profile.ownerId() != null && !profile.ownerId().equals(userId)) {
            throw notFound(id);
        }
        return profile;
    }

    /** Only the owner (or an administrator) may edit, delete, export or change sharing. */
    public ProjectProfile findByOwnerForUser(String id, String userId, boolean admin) {
        ProjectProfile profile = findById(id);
        if (!admin && profile.ownerId() != null && !profile.ownerId().equals(userId)) {
            throw notFound(id);
        }
        return profile;
    }

    public ProjectProfile setShared(String id, boolean shared, String userId, boolean admin) {
        ProjectProfile profile = findByOwnerForUser(id, userId, admin);
        ProjectProfile updated = new ProjectProfile(
                profile.id(),
                profile.name(),
                profile.specJson(),
                profile.specSha256(),
                profile.createdAt(),
                clock.instant(),
                profile.ownerId(),
                shared);
        repository.update(updated);
        return updated;
    }

    /** Clones any visible profile (own or shared) into a new draft owned by the requesting user. */
    public ProjectProfile cloneForUser(String id, String name, String userId, boolean admin) {
        ProjectProfile source = findByIdForUser(id, userId, admin);
        String cloneName = name == null || name.isBlank() ? cloneNameFor(source.name()) : normalizeName(name);
        return create(cloneName, source.specJson(), userId);
    }

    private String cloneNameFor(String sourceName) {
        String base = sourceName + " (copy)";
        String candidate = base;
        int suffix = 2;
        while (repository.existsByName(candidate)) {
            candidate = base + " " + suffix;
            suffix++;
        }
        return normalizeName(candidate);
    }

    public void deleteForUser(String id, String userId, boolean admin) {
        ProjectProfile profile = findByOwnerForUser(id, userId, admin);
        delete(profile.id());
    }

    public ProjectProfile findById(String id) {
        return repository.findById(id).orElseThrow(() -> notFound(id));
    }

    public Page<ProjectProfile> list(PageRequest request) {
        return repository.list(request);
    }

    /** Lists every profile for administrators, or own + shared for members (V2.0 sharing). */
    public Page<ProjectProfile> listForUser(PageRequest request, String userId, boolean admin) {
        return admin ? repository.list(request) : repository.listVisible(request, userId);
    }

    public void delete(String id) {
        if (!repository.deleteById(id)) {
            throw notFound(id);
        }
    }

    private void requireAvailableName(String name, ProjectProfile current) {
        if (repository.existsByName(name)) {
            boolean sameProfile = current != null && current.name().equals(name);
            if (!sameProfile) {
                throw new ForgeXException(ApiErrorCode.CONFLICT, "A profile with that name already exists.");
            }
        }
    }

    private static String normalizeName(String name) {
        if (name == null) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A profile name is required.");
        }
        String normalized = name.strip();
        if (normalized.isEmpty()) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "A profile name is required.");
        }
        if (normalized.length() > MAX_NAME_LENGTH) {
            throw new ForgeXException(
                    ApiErrorCode.VALIDATION_FAILED, "Profile names are limited to " + MAX_NAME_LENGTH + " characters.");
        }
        return normalized;
    }

    private static ForgeXException notFound(String id) {
        return new ForgeXException(ApiErrorCode.NOT_FOUND, "Project profile not found.");
    }
}
