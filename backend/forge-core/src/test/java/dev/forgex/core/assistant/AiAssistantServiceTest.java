package dev.forgex.core.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.catalog.CapabilityDefinition;
import dev.forgex.core.catalog.CatalogParsers;
import dev.forgex.core.catalog.ports.CapabilityDefinitionRepository;
import dev.forgex.core.resolver.Resolver;
import dev.forgex.core.resolver.TestRepositories;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * V3.1 assistant bridge: NOT_CONFIGURED without endpoints, catalog grounding, dry-run resolver
 * validation and metadata-only auditing (the requirements text never reaches the audit log).
 */
class AiAssistantServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-22T10:00:00Z"), ZoneOffset.UTC);
    private static final String GOOD_SUGGESTION =
            "{\"familyId\":\"spring-boot-web\",\"capabilities\":[{\"capabilityId\":\"web\","
                    + "\"providerId\":null,\"versionRange\":\"1.0.0\",\"reason\":\"base\"}],\"notes\":\"\"}";

    private final TestRepositories repositories = new TestRepositories();
    private final List<AuditEvent> audit = new ArrayList<>();
    private AiAssistantService service;
    private AiAssistantAdapter stubAdapter;

    @BeforeEach
    void setUp() {
        repositories.installTemplate(TestRepositories.templateRecord(
                manifestFor("org.forgex.template.spring-boot-web", "spring-boot-web", "web")));
        repositories.installProvider(TestRepositories.providerRecord(
                manifestFor("org.forgex.auth.sa-token", "spring-boot-web", "authentication")));
        stubAdapter = new StubAdapter();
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
        dev.forgex.core.platform.ports.PlatformSettingRepository settings =
                new dev.forgex.core.platform.ports.PlatformSettingRepository() {
                    private final java.util.Map<String, String> map = new java.util.HashMap<>();

                    @Override
                    public java.util.Map<String, String> findAll() {
                        return java.util.Map.copyOf(map);
                    }

                    @Override
                    public void put(String key, String value) {
                        map.put(key, value);
                    }

                    @Override
                    public void delete(String key) {
                        map.remove(key);
                    }
                };
        AiEndpointService endpointService = new AiEndpointService(settings, auditRepository, () -> "ENDPOINT", CLOCK);
        endpointService.save("llm", new AiEndpoint.Definition("L", "http://127.0.0.1:1", "k", "m", "v1"), "a", null);
        service = new AiAssistantService(
                endpointService,
                stubAdapter,
                repositories.compatibilityRepository(),
                capabilitiesRepository(),
                repositories.providerRepository(),
                new Resolver(
                        repositories.templateRepository(),
                        repositories.providerRepository(),
                        capabilitiesRepository(),
                        repositories.compatibilityRepository(),
                        () -> "ID",
                        CLOCK,
                        "0.1.0-SNAPSHOT"),
                auditRepository,
                () -> "AUDIT",
                CLOCK);
    }

    @Test
    void proposesAndDryRunsTheSuggestion() {
        AiAssistantService.Proposal proposal = service.propose("需要一个带认证的 Web 服务", "alice", "t1");

        assertThat(proposal.suggestion().familyId()).isEqualTo("spring-boot-web");
        // The resolver validated the suggestion against the real catalog: the family resolves.
        assertThat(proposal.resolverOutcome().isBlocked()).isFalse();
        assertThat(proposal.resolverOutcome().plan()).isNotNull();
        // Audit is metadata-only: prompt hash present, requirements text absent.
        assertThat(audit).extracting(AuditEvent::eventType).contains("assistant.proposal");
        assertThat(audit.stream()
                        .filter(event -> event.eventType().equals("assistant.proposal"))
                        .findFirst()
                        .orElseThrow()
                        .detailsJson())
                .contains("promptHash")
                .doesNotContain("需要认证")
                .doesNotContain("ai.draft");
    }

    @Test
    void unknownSuggestionsAreRejectedBeforeTheResolver() {
        ((StubAdapter) stubAdapter).reply = "{\"familyId\":\"no-such-family\",\"capabilities\":[],\"notes\":\"\"}";
        assertThatThrownBy(() -> service.propose("r", "a", "t"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("no-such-family");

        ((StubAdapter) stubAdapter).reply =
                "{\"familyId\":\"spring-boot-web\",\"capabilities\":[{\"capabilityId\":\"no-such-cap\","
                        + "\"providerId\":null,\"versionRange\":\"1.0.0\",\"reason\":\"r\"}],\"notes\":\"\"}";
        assertThatThrownBy(() -> service.propose("r", "a", "t"))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("no-such-cap");
        // Rejected suggestions leave no assistant audit trail (only endpoint config changes are audited).
        assertThat(audit).extracting(AuditEvent::eventType).doesNotContain("assistant.proposal");
    }

    @Test
    void withoutAnEndpointTheAssistantStaysOff() {
        AiEndpointService empty = new AiEndpointService(
                new dev.forgex.core.platform.ports.PlatformSettingRepository() {
                    @Override
                    public java.util.Map<String, String> findAll() {
                        return java.util.Map.of();
                    }

                    @Override
                    public void put(String key, String value) {
                        throw new UnsupportedOperationException();
                    }

                    @Override
                    public void delete(String key) {
                        throw new UnsupportedOperationException();
                    }
                },
                auditRepositorySink(),
                () -> "E",
                CLOCK);
        AiAssistantService unconfigured = new AiAssistantService(
                empty,
                stubAdapter,
                repositories.compatibilityRepository(),
                capabilitiesRepository(),
                repositories.providerRepository(),
                new Resolver(
                        repositories.templateRepository(),
                        repositories.providerRepository(),
                        capabilitiesRepository(),
                        repositories.compatibilityRepository(),
                        () -> "ID",
                        CLOCK,
                        "0.1.0-SNAPSHOT"),
                auditRepositorySink(),
                () -> "A",
                CLOCK);

        assertThatThrownBy(() -> unconfigured.propose("r", "a", "t"))
                .isInstanceOf(ForgeXException.class)
                .extracting("code.code")
                .isEqualTo("AI_NOT_CONFIGURED");
    }

    private static class StubAdapter extends AiAssistantAdapter {
        String reply = GOOD_SUGGESTION;

        @Override
        public AiSuggestion propose(AiEndpoint endpoint, String catalogSummary, String requirements) {
            return parseSuggestion(reply);
        }
    }

    private static AuditEventRepository auditRepositorySink() {
        return new AuditEventRepository() {
            @Override
            public void append(AuditEvent event) {}

            @Override
            public dev.forgex.core.shared.Page<AuditEvent> list(
                    dev.forgex.core.shared.PageRequest request, String q, String eventType, String actor) {
                throw new UnsupportedOperationException();
            }

            @Override
            public int deleteOlderThan(Instant cutoff) {
                return 0;
            }
        };
    }

    private CapabilityDefinitionRepository capabilitiesRepository() {
        var root = CatalogParsers.parseYaml(resource("catalog/capabilities.yaml"));
        List<CapabilityDefinition> definitions =
                CatalogParsers.parseCapabilities(root, CatalogParsers.catalogVersion(root));
        return new CapabilityDefinitionRepository() {
            @Override
            public boolean insertIfAbsent(CapabilityDefinition definition) {
                return false;
            }

            @Override
            public Optional<CapabilityDefinition> findById(String capabilityId) {
                return definitions.stream()
                        .filter(definition -> definition.id().equals(capabilityId))
                        .findFirst();
            }

            @Override
            public List<CapabilityDefinition> findAll() {
                return definitions;
            }
        };
    }

    private static byte[] resource(String name) {
        try (var stream = TestRepositories.class.getClassLoader().getResourceAsStream(name)) {
            return stream.readAllBytes();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String manifestFor(String id, String projectKind, String capabilityId) {
        if (id.contains("sa-token")) {
            return """
                {"id":"%s","version":"1.0.0","name":"Sa-Token","description":"Auth provider.",
                 "license":"Apache-2.0","category":"identity","minimumForgeXVersion":"0.1.0",
                 "capabilities":[{"id":"%s","features":[]}],
                 "compatibility":{"java":["21"],"buildTools":[{"id":"maven","versions":["3.9.x"]}],
                   "templates":[{"id":"org.forgex.template.spring-boot-web","versions":[">=1.0.0 <2.0.0"]}]},
                 "requires":[{"capability":"web","reason":"r"}],
                 "generation":{"contributions":[],"scaffolding":[]}}
                """.formatted(id, capabilityId);
        }
        return """
            {"id":"%s","version":"1.0.0","name":"Spring Boot Web","description":"Web template.",
             "license":"Apache-2.0","projectKind":"%s","buildSystems":["maven"],
             "providesCapabilities":["%s"],"requiredCapabilities":[],"optionalCapabilities":[],
             "parametersSchema":"schemas/parameters.schema.json",
             "files":[{"source":"files/pom.xml.ftl","target":"pom.xml","strategy":"create"}],
             "slots":[{"id":"dependencies","kind":"maven-dependencies","target":"pom.xml","merge":"structured-merge"},
                      {"id":"documentation","kind":"documentation","target":"README.md","merge":"append-block"}],
             "compatibility":{"java":["21"],"buildTools":[{"id":"maven","versions":["3.9.x"]}]},
             "minimumForgeXVersion":"0.1.0"}
            """.formatted(id, projectKind, capabilityId);
    }
}
