package dev.forgex.core.packages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** V2.1 registered publisher keys: validation, storage round-trip and auditing. */
class PublisherKeyServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC);

    private final Map<String, String> settings = new HashMap<>();
    private final List<AuditEvent> audit = new ArrayList<>();
    private PublisherKeyService service;
    private String publicKeyBase64;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        publicKeyBase64 = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
        service = new PublisherKeyService(
                new PlatformSettingRepository() {
                    @Override
                    public Map<String, String> findAll() {
                        return Map.copyOf(settings);
                    }

                    @Override
                    public void put(String key, String value) {
                        settings.put(key, value);
                    }

                    @Override
                    public void delete(String key) {
                        settings.remove(key);
                    }
                },
                new AuditEventRepository() {
                    @Override
                    public void append(AuditEvent event) {
                        audit.add(event);
                    }

                    @Override
                    public dev.forgex.core.shared.Page<AuditEvent> list(
                            dev.forgex.core.shared.PageRequest request, String q, String eventType, String actor) {
                        throw new UnsupportedOperationException();
                    }

                    @Override
                    public int deleteOlderThan(Instant cutoff) {
                        throw new UnsupportedOperationException();
                    }
                },
                () -> "01KEY0000000000000000000001",
                CLOCK);
    }

    @Test
    void registersListsAndDeletesPublisherKeys() {
        PublisherKeyService.PublisherKey registered =
                service.register("com.acme.publisher", publicKeyBase64, "admin", "trace-1");

        assertThat(registered.publisherId()).isEqualTo("com.acme.publisher");
        assertThat(registered.publicKey()).isEqualTo(publicKeyBase64);
        assertThat(registered.registeredBy()).isEqualTo("admin");
        assertThat(registered.registeredAt()).isEqualTo(CLOCK.instant());
        assertThat(service.publicKeyFor("com.acme.publisher")).isEqualTo(publicKeyBase64);
        assertThat(service.list()).containsExactly(registered);
        assertThat(audit).extracting(AuditEvent::eventType).containsExactly("publisher-key.register");

        assertThat(service.delete("com.acme.publisher", "admin", "trace-2")).isTrue();
        assertThat(service.publicKeyFor("com.acme.publisher")).isNull();
        assertThat(service.delete("com.acme.publisher", "admin", "trace-2")).isFalse();
        assertThat(audit)
                .extracting(AuditEvent::eventType)
                .containsExactly("publisher-key.register", "publisher-key.delete");
    }

    @Test
    void rejectsInvalidPublisherIdsAndKeys() {
        assertThatThrownBy(() -> service.register("BadPublisher", publicKeyBase64, "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("publisherId");
        assertThatThrownBy(() -> service.register("com.acme.publisher", "not base64!!", "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("Base64");
        assertThatThrownBy(() -> service.register(
                        "com.acme.publisher",
                        Base64.getEncoder().encodeToString(new byte[] {1, 2, 3, 4}),
                        "admin",
                        null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("SubjectPublicKeyInfo");
        assertThat(settings).isEmpty();
        assertThat(audit).isEmpty();
    }

    @Test
    void listSkipsMalformedStoredKeys() {
        service.register("com.acme.publisher", publicKeyBase64, "admin", null);
        settings.put("publisher.key.broken.example", "{not json");

        assertThat(service.list())
                .extracting(PublisherKeyService.PublisherKey::publisherId)
                .containsExactly("com.acme.publisher");
    }
}
