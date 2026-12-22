package dev.forgex.core.assistant;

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

/** V3.1 AI endpoint configuration: validation, settings storage, audit without secrets. */
class AiEndpointServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-22T10:00:00Z"), ZoneOffset.UTC);

    private final Map<String, String> settings = new HashMap<>();
    private final List<AuditEvent> audit = new ArrayList<>();
    private AiEndpointService service;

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
        service = new AiEndpointService(settingRepository, auditRepository, () -> "AI1", CLOCK);
    }

    @Test
    void savesAndReadsBackEndpoints() {
        service.save(
                "internal-llm",
                new AiEndpoint.Definition(
                        "Internal LLM", "https://llm.example.com/v1", "sk-secret", "qwen2.5:14b", "v1"),
                "admin",
                "t1");

        var stored = service.find("internal-llm").orElseThrow();
        assertThat(stored.baseUrl()).isEqualTo("https://llm.example.com/v1");
        assertThat(stored.model()).isEqualTo("qwen2.5:14b");
        assertThat(stored.promptVersion()).isEqualTo("v1");
        assertThat(service.list()).extracting(AiEndpoint::id).containsExactly("internal-llm");
        assertThat(audit).extracting(AuditEvent::eventType).containsExactly("settings.ai-endpoints");
        // The audit trail never carries the API key.
        assertThat(audit.get(0).detailsJson()).doesNotContain("sk-secret");
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThatThrownBy(() -> service.save("Bad Id", definition("https://llm.example.com"), "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("endpoint id");
        assertThatThrownBy(() -> service.save("llm", definition("http://llm.example.com"), "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("https");
        assertThatThrownBy(() -> service.save("llm", definition("https://llm.example.com?x=1"), "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("query");
        assertThatThrownBy(() -> service.save(
                        "llm",
                        new AiEndpoint.Definition("L", "https://llm.example.com", null, "m", "v1"),
                        "admin",
                        null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("apiKey");
        assertThatThrownBy(() -> service.save(
                        "llm", new AiEndpoint.Definition("L", "https://llm.example.com", "k", "", "v1"), "a", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("model");
        assertThat(settings).isEmpty();
    }

    @Test
    void loopbackHttpIsAcceptedForLocalTesting() {
        service.save(
                "local", new AiEndpoint.Definition("Local", "http://127.0.0.1:11434", "k", "llama3", "v1"), "a", null);

        assertThat(service.find("local").orElseThrow().baseUrl()).isEqualTo("http://127.0.0.1:11434");
    }

    @Test
    void deleteRemovesAndReportsMissingEntries() {
        service.save("llm", definition("https://llm.example.com"), "admin", "t1");
        assertThat(service.delete("llm", "admin", "t2")).isTrue();
        assertThat(service.find("llm")).isEmpty();
        assertThat(service.delete("llm", "admin", "t3")).isFalse();
        assertThat(audit).extracting(AuditEvent::eventType).contains("settings.ai-endpoints.delete");
    }

    private static AiEndpoint.Definition definition(String baseUrl) {
        return new AiEndpoint.Definition("Internal LLM", baseUrl, "sk-secret", "qwen2.5:14b", "v1");
    }
}
