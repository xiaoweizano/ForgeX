package dev.forgex.core.packages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** V2.2 private registries: configuration validation, settings storage and auditing. */
class PrivateRegistryServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC);

    private final Map<String, String> settings = new HashMap<>();
    private final List<AuditEvent> audit = new ArrayList<>();
    private PrivateRegistryService service;

    @BeforeEach
    void setUp() {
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
        service = new PrivateRegistryService(settingRepository, auditRepository, () -> "REG1", CLOCK);
    }

    @Test
    void savesAndReadsBackRegistries() {
        service.save(
                "corp-registry",
                new PrivateRegistry.Definition(
                        "Corp Registry", "https://packages.example.com/", "registry-reader", "secret-pw"),
                "admin",
                "t1");

        var stored = service.find("corp-registry").orElseThrow();
        assertThat(stored.name()).isEqualTo("Corp Registry");
        // The trailing slash is normalized away so URL building stays predictable.
        assertThat(stored.baseUrl()).isEqualTo("https://packages.example.com");
        assertThat(stored.username()).isEqualTo("registry-reader");
        assertThat(stored.password()).isEqualTo("secret-pw");

        assertThat(service.list()).extracting(PrivateRegistry::id).containsExactly("corp-registry");
        assertThat(audit).extracting(AuditEvent::eventType).containsExactly("settings.registries");
        // The audit trail never carries the password.
        assertThat(audit.get(0).detailsJson()).doesNotContain("secret-pw");
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThatThrownBy(() -> service.save("Bad Id", definition("https://packages.example.com"), "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("registry id");
        assertThatThrownBy(() -> service.save("corp", definition(null), "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("baseUrl");
        assertThatThrownBy(() -> service.save(
                        "corp",
                        new PrivateRegistry.Definition(null, "https://packages.example.com", "reader", "pw"),
                        "admin",
                        null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("name");
        assertThatThrownBy(() -> service.save("corp", definition("http://packages.example.com"), "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("https");
        assertThatThrownBy(() -> service.save("corp", definition("https://packages.example.com?x=1"), "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("query");
        assertThatThrownBy(
                        () -> service.save("corp", definition("https://user:pw@packages.example.com"), "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("credentials");
        assertThatThrownBy(() -> service.save(
                        "corp",
                        new PrivateRegistry.Definition("Corp", "https://packages.example.com", "  ", "pw"),
                        "admin",
                        null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("username");
        assertThatThrownBy(() -> service.save(
                        "corp",
                        new PrivateRegistry.Definition("Corp", "https://packages.example.com", "reader", ""),
                        "admin",
                        null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("password");
        assertThat(settings).isEmpty();
    }

    @Test
    void loopbackHttpIsAcceptedForLocalTesting() {
        service.save(
                "local", new PrivateRegistry.Definition("Local", "http://127.0.0.1:8080", "reader", "pw"), "a", null);
        service.save(
                "localhost",
                new PrivateRegistry.Definition("Local", "http://localhost:9000", "reader", "pw"),
                "a",
                null);

        assertThat(service.find("local").orElseThrow().baseUrl()).isEqualTo("http://127.0.0.1:8080");
        assertThat(service.find("localhost").orElseThrow().baseUrl()).isEqualTo("http://localhost:9000");
    }

    @Test
    void deleteRemovesAndReportsMissingEntries() {
        service.save("corp", definition("https://packages.example.com"), "admin", "t1");
        assertThat(service.delete("corp", "admin", "t2")).isTrue();
        assertThat(service.find("corp")).isEmpty();
        assertThat(service.delete("corp", "admin", "t3")).isFalse();
        assertThat(audit).extracting(AuditEvent::eventType).contains("settings.registries.delete");
    }

    private static PrivateRegistry.Definition definition(String baseUrl) {
        return new PrivateRegistry.Definition("Corp Registry", baseUrl, "registry-reader", "secret-pw");
    }
}
