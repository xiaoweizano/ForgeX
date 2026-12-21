package dev.forgex.core.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Registered package publisher keys (V2.1). Administrators register the Base64 X.509
 * SubjectPublicKeyInfo of a publisher's public key; the import pipeline verifies manifest
 * signatures against it (and falls back to statically configured {@code forgex.publishers} keys).
 * Private keys never reach the platform. Stored as {@code publisher.key.<publisherId>} settings.
 */
public class PublisherKeyService {

    private static final String PREFIX = "publisher.key.";
    private static final Pattern PUBLISHER_ID_PATTERN = Pattern.compile("^[a-z][a-z0-9]*(\\.[a-z][a-z0-9-]*)+$");

    private final PlatformSettingRepository settingRepository;
    private final AuditEventRepository auditRepository;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public PublisherKeyService(
            PlatformSettingRepository settingRepository,
            AuditEventRepository auditRepository,
            IdGenerator idGenerator,
            Clock clock) {
        this.settingRepository = settingRepository;
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    /** A registered publisher public key. */
    public record PublisherKey(String publisherId, String publicKey, Instant registeredAt, String registeredBy) {}

    public List<PublisherKey> list() {
        List<PublisherKey> keys = new ArrayList<>();
        for (Map.Entry<String, String> entry : settingRepository.findAll().entrySet()) {
            if (entry.getKey() == null || !entry.getKey().startsWith(PREFIX)) {
                continue;
            }
            parseStored(entry.getKey().substring(PREFIX.length()), entry.getValue())
                    .ifPresent(keys::add);
        }
        keys.sort(Comparator.comparing(PublisherKey::publisherId));
        return List.copyOf(keys);
    }

    public Optional<PublisherKey> find(String publisherId) {
        if (publisherId == null || !PUBLISHER_ID_PATTERN.matcher(publisherId).matches()) {
            return Optional.empty();
        }
        String stored = settingRepository.findAll().get(PREFIX + publisherId);
        return stored == null ? Optional.empty() : parseStored(publisherId, stored);
    }

    /** Creates or replaces a publisher key after validating the identifier and the public key. */
    public PublisherKey register(String publisherId, String publicKeyBase64, String actor, String traceId) {
        if (publisherId == null || !PUBLISHER_ID_PATTERN.matcher(publisherId).matches()) {
            throw invalid("publisherId must be a reverse-DNS identifier (e.g. com.acme.publisher).");
        }
        if (publicKeyBase64 == null || publicKeyBase64.isBlank()) {
            throw invalid("publicKey is required (Base64 X.509 SubjectPublicKeyInfo).");
        }
        String normalizedKey = publicKeyBase64.strip();
        requireUsablePublicKey(normalizedKey);
        Instant now = clock.instant();
        String registeredBy = actor == null || actor.isBlank() ? "system" : actor;
        settingRepository.put(
                PREFIX + publisherId, Json.toJson(new StoredKey(normalizedKey, now.toString(), registeredBy)));
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "publisher-key.register",
                registeredBy,
                "publisher",
                publisherId,
                Json.toJson(Map.of("publisherId", publisherId)),
                traceId,
                now));
        return new PublisherKey(publisherId, normalizedKey, now, registeredBy);
    }

    /** Removes one registered key; returns false when it does not exist. */
    public boolean delete(String publisherId, String actor, String traceId) {
        if (publisherId == null || !PUBLISHER_ID_PATTERN.matcher(publisherId).matches()) {
            return false;
        }
        Optional<PublisherKey> existing = find(publisherId);
        if (existing.isEmpty()) {
            return false;
        }
        settingRepository.delete(PREFIX + publisherId);
        auditRepository.append(new AuditEvent(
                idGenerator.generate(),
                "publisher-key.delete",
                actor == null || actor.isBlank() ? "system" : actor,
                "publisher",
                publisherId,
                Json.toJson(Map.of("publisherId", publisherId)),
                traceId,
                clock.instant()));
        return true;
    }

    /** The registered public key for a publisher, or {@code null} when none is registered. */
    public String publicKeyFor(String publisherId) {
        return find(publisherId).map(PublisherKey::publicKey).orElse(null);
    }

    private static void requireUsablePublicKey(String base64) {
        byte[] der;
        try {
            der = Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw invalid("publicKey is not valid Base64.");
        }
        if (der.length > 4096) {
            throw invalid("publicKey is too large.");
        }
        for (String algorithm : List.of("RSA", "EC", "Ed25519")) {
            try {
                KeyFactory.getInstance(algorithm).generatePublic(new X509EncodedKeySpec(der));
                return;
            } catch (GeneralSecurityException | IllegalArgumentException ignored) {
                // try the next key algorithm
            }
        }
        throw invalid("publicKey must be a Base64 X.509 SubjectPublicKeyInfo (RSA, EC or Ed25519).");
    }

    private Optional<PublisherKey> parseStored(String publisherId, String content) {
        try {
            StoredKey stored = Json.convert(Json.parseJson(content), StoredKey.class);
            if (stored.publicKey() == null || stored.registeredAt() == null) {
                return Optional.empty();
            }
            return Optional.of(new PublisherKey(
                    publisherId, stored.publicKey(), Instant.parse(stored.registeredAt()), stored.registeredBy()));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static ForgeXException invalid(String message) {
        return new ForgeXException(ApiErrorCode.VALIDATION_FAILED, message);
    }

    private record StoredKey(String publicKey, String registeredAt, String registeredBy) {}
}
