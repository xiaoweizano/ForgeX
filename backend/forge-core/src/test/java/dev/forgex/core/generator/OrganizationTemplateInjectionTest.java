package dev.forgex.core.generator;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.ports.PackageBlobStore;
import dev.forgex.core.resolver.OrganizationTemplate;
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import dev.forgex.core.resolver.Resolver.ResolutionOutcome;
import dev.forgex.core.resolver.TestRepositories;
import dev.forgex.core.validator.ArchiveInspector;
import dev.forgex.core.validator.ArchiveLimits;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** V2.1 custom organization templates: frozen into the plan and added to generated projects. */
class OrganizationTemplateInjectionTest {

    private static final OrganizationTemplate ORG_TEMPLATE = new OrganizationTemplate(List.of(
            new OrganizationTemplate.FileTemplate("docs/CODEOWNERS", "* @acme/${project.artifactId}-owners\n"),
            new OrganizationTemplate.FileTemplate("LICENSE.acme", "Proprietary license for ${project.groupId}\n")));

    @Test
    void rendersOrganizationFilesWithTheProjectModel() {
        Fixture fixture = new Fixture(ORG_TEMPLATE);

        ResolutionOutcome outcome = fixture.resolver.resolve(spec(), false);
        assertThat(outcome.status()).isNotEqualTo("blocked");
        assertThat(outcome.plan().path("organizationFiles")).hasSize(2);

        GeneratedProject project = fixture.generator.generate(outcome.plan());
        assertThat(project.files()).containsKey("docs/CODEOWNERS");
        assertThat(project.files()).containsKey("LICENSE.acme");
        assertThat(text(project.files().get("docs/CODEOWNERS"))).isEqualTo("* @acme/demo-service-owners\n");
        assertThat(text(project.files().get("LICENSE.acme"))).isEqualTo("Proprietary license for com.acme\n");
        // Deterministic output and report lists the organization files.
        assertThat(fixture.generator.generate(outcome.plan()).zip()).isEqualTo(project.zip());
        assertThat(project.report().toString()).contains("docs/CODEOWNERS");
    }

    @Test
    void collisionWithAGeneratedFileBlocksThePlan() {
        Fixture fixture = new Fixture(
                new OrganizationTemplate(List.of(new OrganizationTemplate.FileTemplate("pom.xml", "clobber"))));

        ResolutionOutcome outcome = fixture.resolver.resolve(spec(), false);
        assertThat(outcome.status()).isEqualTo("blocked");
        assertThat(outcome.diagnostics())
                .extracting(diagnostic -> diagnostic.code())
                .contains("ORG_TEMPLATE_COLLISION");
    }

    @Test
    void plansWithoutOrganizationTemplateStayUnchanged() {
        Fixture fixture = new Fixture(OrganizationTemplate.disabled());

        ResolutionOutcome outcome = fixture.resolver.resolve(spec(), false);
        assertThat(outcome.status()).isNotEqualTo("blocked");
        assertThat(outcome.plan().has("organizationFiles")).isFalse();
        GeneratedProject project = fixture.generator.generate(outcome.plan());
        assertThat(project.files()).doesNotContainKey("docs/CODEOWNERS").doesNotContainKey("LICENSE.acme");
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static ProjectSpec spec() {
        return new ProjectSpec(
                "org.example.template",
                "1.0.0",
                "com.acme",
                "demo-service",
                "Demo Service",
                "Organization template fixture.",
                "com.acme.demo",
                "0.1.0-SNAPSHOT",
                "21",
                "maven",
                null,
                List.of(),
                dev.forgex.core.packages.Json.mapper().createObjectNode(),
                null,
                true,
                List.of());
    }

    private static final class Fixture {
        final Resolver resolver;
        final Generator generator;

        Fixture(OrganizationTemplate organizationTemplate) {
            TestRepositories repositories = new TestRepositories();
            byte[] templateArchive = DeterministicZip.build(templateFiles());
            byte[] providerArchive = DeterministicZip.build(providerFiles());
            repositories.installTemplate(TestRepositories.templateRecordWithDigest(
                    templateManifest(), dev.forgex.common.hash.Sha256.hex(templateArchive), "templates/1.0.0.zip"));
            repositories.installProvider(TestRepositories.providerRecordWithDigest(
                    providerManifest(), dev.forgex.common.hash.Sha256.hex(providerArchive), "providers/1.0.0.zip"));
            FakeBlobStore blobStore = new FakeBlobStore();
            blobStore.put("templates/1.0.0.zip", templateArchive);
            blobStore.put("providers/1.0.0.zip", providerArchive);
            resolver = new Resolver(
                    repositories.templateRepository(),
                    repositories.providerRepository(),
                    repositories.capabilityRepository(),
                    repositories.compatibilityRepository(),
                    new dev.forgex.common.id.UlidIdGenerator(),
                    java.time.Clock.systemUTC(),
                    "0.1.0-SNAPSHOT",
                    Map::of,
                    dev.forgex.core.resolver.PackagePolicy::disabled,
                    dev.forgex.core.resolver.CompatibilityMatrix::disabled,
                    dev.forgex.core.resolver.DependencyMirrors::disabled,
                    () -> organizationTemplate);
            generator = new Generator(
                    repositories.templateRepository(),
                    repositories.providerRepository(),
                    blobStore,
                    new ArchiveInspector(),
                    new ArchiveLimits(4_000_000, 500, 1_000_000, 8_000_000, 200),
                    GenerationLimits.defaults(),
                    new FreeMarkerRenderer(),
                    "0.1.0-SNAPSHOT");
        }
    }

    private static String templateManifest() {
        return """
                {"id":"org.example.template","version":"1.0.0","schemaVersion":"1","name":"Org Template Fixture",
                 "description":"Organization template fixture.","license":"Apache-2.0","projectKind":"spring-boot-web",
                 "minimumForgeXVersion":"0.1.0","buildSystems":["maven"],
                 "compatibility":{"java":["21"]},"parametersSchema":"schemas/parameters.schema.json",
                 "providesCapabilities":[],"dependencies":[],"files":[
                   {"source":"files/pom.xml.ftl","target":"pom.xml","strategy":"create"}
                 ],"slots":[{"id":"deps","kind":"maven-dependencies","target":"pom.xml","merge":"structured-merge"}]}
                """;
    }

    private static Map<String, byte[]> templateFiles() {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("template.yaml", templateManifest().getBytes(StandardCharsets.UTF_8));
        files.put(
                "schemas/parameters.schema.json",
                "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{}}"
                        .getBytes(StandardCharsets.UTF_8));
        files.put("files/pom.xml.ftl", """
                <?xml version="1.0" encoding="UTF-8"?>
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>${project.groupId?xml}</groupId>
                  <artifactId>${project.artifactId?xml}</artifactId>
                  <version>${project.version?xml}</version>
                  <build><plugins/></build>
                </project>
                """.getBytes(StandardCharsets.UTF_8));
        return files;
    }

    private static String providerManifest() {
        return """
                {"id":"org.example.org-provider","version":"1.0.0","schemaVersion":"1","name":"Org Provider",
                 "description":"Organization fixture provider.","license":"Apache-2.0","category":"integration",
                 "minimumForgeXVersion":"0.1.0","capabilities":[],"generation":{"contributions":[],"scaffolding":[]}}
                """;
    }

    private static Map<String, byte[]> providerFiles() {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("provider.yaml", providerManifest().getBytes(StandardCharsets.UTF_8));
        files.put("README.md", "provider".getBytes(StandardCharsets.UTF_8));
        return files;
    }

    private static final class FakeBlobStore implements PackageBlobStore {
        private final Map<String, byte[]> blobs = new LinkedHashMap<>();

        void put(String key, byte[] content) {
            blobs.put(key, content);
        }

        @Override
        public String store(PackageType type, byte[] content) {
            throw new UnsupportedOperationException();
        }

        @Override
        public byte[] read(PackageType type, String storageKey) {
            return blobs.get(storageKey);
        }
    }
}
