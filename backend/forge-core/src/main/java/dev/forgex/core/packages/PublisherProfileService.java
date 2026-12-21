package dev.forgex.core.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import dev.forgex.core.shared.PageRequest;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Publisher directory (V2.2): administrator-authored publisher profiles combined with the signing
 * key registry and the catalog's manifest publisher ids. Stored as
 * {@code publisher.profile.<publisherId>} settings; the directory lists every known publisher —
 * profiled, key-registered or referenced by an installed package's manifest.
 */
public class PublisherProfileService {

    private static final String PREFIX = "publisher.profile.";
    private static final Pattern PUBLISHER_ID_PATTERN = Pattern.compile("^[a-z][a-z0-9]*(\\.[a-z][a-z0-9-]*)+$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]{1,200}\\.[A-Za-z]{2,}$");
    private static final int MAX_IDS = 200;

    private final PlatformSettingRepository settingRepository;
    private final PublisherKeyService publisherKeyService;
    private final ProviderPackageRepository providerRepository;
    private final TemplatePackageRepository templateRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public PublisherProfileService(
            PlatformSettingRepository settingRepository,
            PublisherKeyService publisherKeyService,
            ProviderPackageRepository providerRepository,
            TemplatePackageRepository templateRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.settingRepository = settingRepository;
        this.publisherKeyService = publisherKeyService;
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    /** One publisher in the directory: profile (when authored), key status and package counts. */
    public record DirectoryEntry(
            String publisherId,
            String displayName,
            String description,
            String homepage,
            String contactEmail,
            boolean keyRegistered,
            int providerPackages,
            int templatePackages,
            Instant updatedAt,
            String updatedBy) {}

    /** All known publishers, sorted by id. */
    public List<DirectoryEntry> directory() {
        Map<String, Integer> providerCounts = countPackages(true);
        Map<String, Integer> templateCounts = countPackages(false);
        java.util.Set<String> known = new java.util.TreeSet<>();
        known.addAll(profileIds());
        publisherKeyService.list().forEach(key -> known.add(key.publisherId()));
        known.addAll(providerCounts.keySet());
        known.addAll(templateCounts.keySet());
        List<DirectoryEntry> entries = new ArrayList<>();
        for (String publisherId : known) {
            Optional<PublisherProfile> profile = find(publisherId);
            entries.add(new DirectoryEntry(
                    publisherId,
                    profile.map(PublisherProfile::displayName).orElse(publisherId),
                    profile.map(PublisherProfile::description).orElse(""),
                    profile.map(PublisherProfile::homepage).orElse(""),
                    profile.map(PublisherProfile::contactEmail).orElse(""),
                    publisherKeyService.publicKeyFor(publisherId) != null,
                    providerCounts.getOrDefault(publisherId, 0),
                    templateCounts.getOrDefault(publisherId, 0),
                    profile.map(PublisherProfile::updatedAt).orElse(null),
                    profile.map(PublisherProfile::updatedBy).orElse(null)));
        }
        return List.copyOf(entries);
    }

    public Optional<PublisherProfile> find(String publisherId) {
        if (publisherId == null || !PUBLISHER_ID_PATTERN.matcher(publisherId).matches()) {
            return Optional.empty();
        }
        String stored = settingRepository.findAll().get(PREFIX + publisherId);
        return stored == null ? Optional.empty() : parseStored(publisherId, stored);
    }

    /** Creates or replaces a publisher profile after validation; audited. */
    public PublisherProfile save(
            String publisherId, PublisherProfile.Definition definition, String actor, String traceId) {
        if (publisherId == null || !PUBLISHER_ID_PATTERN.matcher(publisherId).matches()) {
            throw invalid("publisherId must be a reverse-DNS identifier (e.g. com.acme.publishing).");
        }
        if (definition == null) {
            throw invalid("A publisher profile definition is required.");
        }
        String displayName =
                definition.displayName() == null ? "" : definition.displayName().strip();
        if (displayName.isEmpty() || displayName.length() > 120) {
            throw invalid("displayName is required and must be at most 120 characters.");
        }
        String description =
                definition.description() == null ? "" : definition.description().strip();
        if (description.length() > 1000) {
            throw invalid("description must be at most 1000 characters.");
        }
        String homepage =
                definition.homepage() == null ? "" : definition.homepage().strip();
        if (!homepage.isEmpty() && !validUrl(homepage)) {
            throw invalid("homepage must be an https URL (http is accepted for localhost only) without credentials,"
                    + " query or fragment.");
        }
        String contactEmail = definition.contactEmail() == null
                ? ""
                : definition.contactEmail().strip();
        if (!contactEmail.isEmpty() && !EMAIL_PATTERN.matcher(contactEmail).matches()) {
            throw invalid("contactEmail is not a valid email address.");
        }
        Instant now = clock.instant();
        String updatedBy = actor == null || actor.isBlank() ? "system" : actor;
        settingRepository.put(
                PREFIX + publisherId,
                Json.toJson(new StoredProfile(
                        displayName, description, homepage, contactEmail, now.toString(), updatedBy)));
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "publisher.profile.save",
                updatedBy,
                "publisher",
                publisherId,
                Json.toJson(Map.of("publisherId", publisherId, "displayName", displayName)),
                traceId,
                now));
        return new PublisherProfile(publisherId, displayName, description, homepage, contactEmail, now, updatedBy);
    }

    /** Removes one publisher profile; returns false when none exists. */
    public boolean delete(String publisherId, String actor, String traceId) {
        if (publisherId == null || !PUBLISHER_ID_PATTERN.matcher(publisherId).matches()) {
            return false;
        }
        if (find(publisherId).isEmpty()) {
            return false;
        }
        settingRepository.delete(PREFIX + publisherId);
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "publisher.profile.delete",
                actor == null || actor.isBlank() ? "system" : actor,
                "publisher",
                publisherId,
                Json.toJson(Map.of("publisherId", publisherId)),
                traceId,
                clock.instant()));
        return true;
    }

    private java.util.Set<String> profileIds() {
        java.util.Set<String> ids = new java.util.TreeSet<>();
        settingRepository.findAll().keySet().forEach(key -> {
            if (key != null && key.startsWith(PREFIX)) {
                ids.add(key.substring(PREFIX.length()));
            }
        });
        return ids;
    }

    /** Counts distinct package ids whose effective version's manifest declares the publisher. */
    private Map<String, Integer> countPackages(boolean provider) {
        Map<String, Integer> counts = new java.util.TreeMap<>();
        List<String> ids = new ArrayList<>();
        int page = 1;
        while (true) {
            var result = provider
                    ? providerRepository.listPackageIds(new PageRequest(page, MAX_IDS), null, null, null, false)
                    : templateRepository.listPackageIds(new PageRequest(page, MAX_IDS), null, null, null, false);
            ids.addAll(result.items());
            if (page >= result.totalPages() || result.items().isEmpty()) {
                break;
            }
            page++;
        }
        for (String packageId : ids) {
            List<? extends InstalledPackageRecord> versions =
                    provider ? providerRepository.listVersions(packageId) : templateRepository.listVersions(packageId);
            versions.stream()
                    .filter(record -> !record.tombstoned())
                    .map(record -> PackageMetadata.from(record).publisherId())
                    .filter(publisherId -> publisherId != null && !publisherId.isBlank())
                    .distinct()
                    .forEach(publisherId -> counts.merge(publisherId, 1, Integer::sum));
        }
        return counts;
    }

    /** https URL, or http for loopback; no credentials, query or fragment. */
    static boolean validUrl(String url) {
        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            String host = uri.getHost();
            if (host == null
                    || host.isBlank()
                    || uri.getUserInfo() != null
                    || uri.getQuery() != null
                    || uri.getFragment() != null) {
                return false;
            }
            if ("https".equals(scheme)) {
                return true;
            }
            boolean loopback = "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host);
            return "http".equals(scheme) && loopback;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    private Optional<PublisherProfile> parseStored(String publisherId, String content) {
        try {
            StoredProfile stored = Json.convert(Json.parseJson(content), StoredProfile.class);
            if (stored.displayName() == null || stored.displayName().isBlank()) {
                return Optional.empty();
            }
            return Optional.of(new PublisherProfile(
                    publisherId,
                    stored.displayName(),
                    stored.description(),
                    stored.homepage(),
                    stored.contactEmail(),
                    Instant.parse(stored.updatedAt()),
                    stored.updatedBy()));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static ForgeXException invalid(String message) {
        return new ForgeXException(ApiErrorCode.VALIDATION_FAILED, message);
    }

    private record StoredProfile(
            String displayName,
            String description,
            String homepage,
            String contactEmail,
            String updatedAt,
            String updatedBy) {}
}
