package dev.forgex.core.stacks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ForgeXException;
import dev.forgex.common.id.IdGenerator;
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

/** V2.1 golden paths: validation against installed packages and the capability catalog. */
class GoldenPathServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC);
    private static final IdGenerator IDS = () -> "01AUDIT0000000000000000001";

    private final TestRepositories repositories = new TestRepositories();
    private final Map<String, String> settings = new HashMap<>();
    private final List<AuditEvent> audit = new ArrayList<>();

    private GoldenPathService service;

    @BeforeEach
    void setUp() {
        repositories.installTemplate(TestRepositories.templateRecord("""
                {"id":"org.example.template","version":"1.0.0","name":"Example Template",
                 "description":"Example template.","license":"Apache-2.0","projectKind":"spring-boot-web",
                 "minimumForgeXVersion":"0.1.0","buildSystems":["maven"],"providesCapabilities":["web"]}
                """));
        repositories.installProvider(TestRepositories.providerRecord("""
                {"id":"org.example.auth","version":"1.0.0","name":"Example Auth",
                 "description":"Example provider.","license":"Apache-2.0","category":"identity",
                 "minimumForgeXVersion":"0.1.0","capabilities":[{"id":"authentication","features":[]}]}
                """));
        service = new GoldenPathService(
                repositories.providerRepository(),
                repositories.templateRepository(),
                repositories.capabilityRepository(),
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
                    public int deleteOlderThan(java.time.Instant cutoff) {
                        throw new UnsupportedOperationException();
                    }
                },
                IDS,
                CLOCK);
    }

    private static GoldenPath.Definition stackDefinition() {
        return new GoldenPath.Definition(
                "Spring Web + Sa-Token",
                "Approved baseline",
                new GoldenPath.TemplateRef("org.example.template", "1.x"),
                new GoldenPath.BuildRef("maven"),
                List.of(new GoldenPath.CapabilityRef(
                        "authentication",
                        "primary",
                        new GoldenPath.ProviderRef("org.example.auth", "1.x"),
                        Map.of("tokenName", "forge-token"))),
                Map.of("serverPort", 8080));
    }

    @Test
    void saveStoresValidatedStackAndAuditsIt() {
        GoldenPath saved = service.save("spring-web-auth", stackDefinition(), "admin", "trace-1");

        assertThat(saved.id()).isEqualTo("spring-web-auth");
        assertThat(saved.build().system()).isEqualTo("maven");
        assertThat(saved.capabilities()).hasSize(1);
        assertThat(saved.capabilities().get(0).provider().id()).isEqualTo("org.example.auth");
        assertThat(saved.parameters()).containsEntry("serverPort", 8080);
        assertThat(saved.updatedAt()).isEqualTo(CLOCK.instant());
        assertThat(saved.updatedBy()).isEqualTo("admin");
        assertThat(settings).containsKey("golden-path.spring-web-auth");
        assertThat(audit).extracting(AuditEvent::eventType).containsExactly("golden-path.save");

        // Round-trip through the stored JSON.
        assertThat(service.find("spring-web-auth")).isPresent().get().isEqualTo(saved);
        assertThat(service.list()).containsExactly(saved);
    }

    @Test
    void rejectsUnknownOrMismatchingPackagesAndCapabilities() {
        assertThatThrownBy(() -> service.save(
                        "stack",
                        withTemplate(stackDefinition(), new GoldenPath.TemplateRef("org.example.unknown", "*")),
                        "admin",
                        null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("Unknown template");
        assertThatThrownBy(() -> service.save(
                        "stack",
                        withCapability(stackDefinition(), "authentication", "org.example.unknown"),
                        "admin",
                        null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("Unknown provider");
        assertThatThrownBy(() -> service.save(
                        "stack",
                        withCapability(stackDefinition(), "no-such-capability", "org.example.auth"),
                        "admin",
                        null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("Unknown capability");
        assertThatThrownBy(() -> service.save(
                        "stack", withCapability(stackDefinition(), "database", "org.example.auth"), "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("does not implement capability");
        assertThatThrownBy(() -> service.save(
                        "stack",
                        withTemplate(
                                stackDefinition(), new GoldenPath.TemplateRef("org.example.template", "[1.0,2.0)")),
                        "admin",
                        null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("Invalid version range");
        assertThatThrownBy(() -> service.save("Bad_Id", stackDefinition(), "admin", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("Stack id");
        assertThat(settings).isEmpty();
        assertThat(audit).isEmpty();
    }

    @Test
    void acceptsEveryCatalogBuildSystem() {
        for (String system : List.of("gradle", "npm", "pip", "go", "dotnet")) {
            GoldenPath.Definition definition = new GoldenPath.Definition(
                    stackDefinition().name(),
                    stackDefinition().description(),
                    stackDefinition().template(),
                    new GoldenPath.BuildRef(system),
                    stackDefinition().capabilities(),
                    stackDefinition().parameters());

            GoldenPath saved = service.save("stack-" + system, definition, "admin", null);

            assertThat(saved.build().system()).isEqualTo(system);
        }
        assertThatThrownBy(() -> service.save(
                        "stack-bad",
                        new GoldenPath.Definition(
                                stackDefinition().name(),
                                stackDefinition().description(),
                                stackDefinition().template(),
                                new GoldenPath.BuildRef("bazel"),
                                stackDefinition().capabilities(),
                                stackDefinition().parameters()),
                        "admin",
                        null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("Stack build system");
    }

    @Test
    void deleteRemovesTheStackAndAuditsIt() {
        service.save("spring-web-auth", stackDefinition(), "admin", "trace-1");
        audit.clear();

        assertThat(service.delete("spring-web-auth", "admin", "trace-2")).isTrue();
        assertThat(settings).isEmpty();
        assertThat(service.find("spring-web-auth")).isEmpty();
        assertThat(service.delete("spring-web-auth", "admin", "trace-2")).isFalse();
        assertThat(audit).extracting(AuditEvent::eventType).containsExactly("golden-path.delete");
    }

    @Test
    void listSkipsMalformedStoredDocuments() {
        service.save("good", stackDefinition(), "admin", null);
        settings.put("golden-path.broken", "{not json");
        settings.put("unrelated.key", "ignored");

        assertThat(service.list()).extracting(GoldenPath::id).containsExactly("good");
    }

    private static GoldenPath.Definition withTemplate(GoldenPath.Definition base, GoldenPath.TemplateRef template) {
        return new GoldenPath.Definition(
                base.name(), base.description(), template, base.build(), base.capabilities(), base.parameters());
    }

    private static GoldenPath.Definition withCapability(
            GoldenPath.Definition base, String capability, String providerId) {
        return new GoldenPath.Definition(
                base.name(),
                base.description(),
                base.template(),
                base.build(),
                List.of(new GoldenPath.CapabilityRef(
                        capability, "primary", new GoldenPath.ProviderRef(providerId, "*"), Map.of())),
                base.parameters());
    }
}
