package dev.forgex.core.packages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import dev.forgex.core.resolver.TestRepositories;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** V2.2 publisher directory: profiles, key status and package counts. */
class PublisherProfileServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC);

    private final TestRepositories repositories = new TestRepositories();
    private final Map<String, String> settings = new HashMap<>();
    private final List<AuditEvent> audit = new ArrayList<>();
    private PublisherProfileService service;

    @BeforeEach
    void setUp() {
        repositories.installProvider(TestRepositories.providerRecord("""
                {"id":"org.example.auth","version":"1.0.0","name":"Example Auth","description":"Example.",
                 "license":"Apache-2.0","category":"identity","minimumForgeXVersion":"0.1.0",
                 "capabilities":[{"id":"authentication","features":[]}],
                 "signing":{"publisherId":"com.acme.publishing","keyId":"k-12345678","algorithm":"SHA256withRSA","signature":"AAAA"},
                 "generation":{"contributions":[],"scaffolding":[]}}
                """));
        PlatformSettingRepository settingRepository = new PlatformSettingRepository() {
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
        };
        AuditEventRepository auditRepository = new AuditEventRepository() {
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
        };
        PublisherKeyService keys = new PublisherKeyService(settingRepository, auditRepository, () -> "KEY1", CLOCK);
        service = new PublisherProfileService(
                settingRepository,
                keys,
                repositories.providerRepository(),
                repositories.templateRepository(),
                auditRepository,
                () -> "PROFILE1",
                CLOCK);
    }

    @Test
    void directoryCombinesProfilesKeysAndManifestPublishers() {
        // The manifest publisher is known before any profile or key exists.
        List<PublisherProfileService.DirectoryEntry> initial = service.directory();
        assertThat(initial).hasSize(1);
        assertThat(initial.get(0).publisherId()).isEqualTo("com.acme.publishing");
        assertThat(initial.get(0).keyRegistered()).isFalse();
        assertThat(initial.get(0).providerPackages()).isEqualTo(1);

        PublisherProfile saved = service.save(
                "com.acme.publishing",
                new PublisherProfile.Definition(
                        "Acme Publishing", "Core packages", "https://acme.example", "team@acme.example"),
                "admin",
                "trace-1");

        assertThat(saved.displayName()).isEqualTo("Acme Publishing");
        assertThat(saved.updatedBy()).isEqualTo("admin");
        assertThat(audit).extracting(AuditEvent::eventType).containsExactly("publisher.profile.save");

        PublisherProfileService.DirectoryEntry entry = service.directory().get(0);
        assertThat(entry.displayName()).isEqualTo("Acme Publishing");
        assertThat(entry.homepage()).isEqualTo("https://acme.example");
        assertThat(entry.contactEmail()).isEqualTo("team@acme.example");
        assertThat(entry.providerPackages()).isEqualTo(1);
        assertThat(entry.templatePackages()).isZero();

        assertThat(service.delete("com.acme.publishing", "admin", "trace-2")).isTrue();
        assertThat(service.find("com.acme.publishing")).isEmpty();
        assertThat(service.delete("com.acme.publishing", "admin", "trace-2")).isFalse();
        assertThat(audit)
                .extracting(AuditEvent::eventType)
                .containsExactly("publisher.profile.save", "publisher.profile.delete");
    }

    @Test
    void rejectsInvalidProfiles() {
        assertThatThrownBy(() -> service.save("BadId", new PublisherProfile.Definition("x", "", "", ""), "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("publisherId");
        assertThatThrownBy(() -> service.save(
                        "com.acme.publishing", new PublisherProfile.Definition("  ", "", "", ""), "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("displayName");
        assertThatThrownBy(() -> service.save(
                        "com.acme.publishing",
                        new PublisherProfile.Definition("Acme", "", "http://acme.example", ""),
                        "admin",
                        null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("homepage");
        assertThatThrownBy(() -> service.save(
                        "com.acme.publishing",
                        new PublisherProfile.Definition("Acme", "", "", "not-an-email"),
                        "admin",
                        null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("contactEmail");
        assertThat(settings).isEmpty();
        assertThat(audit).isEmpty();
    }
}
