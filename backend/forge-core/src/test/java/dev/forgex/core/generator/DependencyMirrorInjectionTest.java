package dev.forgex.core.generator;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.ports.PackageBlobStore;
import dev.forgex.core.resolver.DependencyMirrors;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** V2.1 private mirrors: frozen into the plan and injected into generated build files. */
class DependencyMirrorInjectionTest {

    private static final List<DependencyMirrors.Mirror> MIRRORS = List.of(
            new DependencyMirrors.Mirror("acme", "https://repo.acme.example/repository/maven-public"),
            new DependencyMirrors.Mirror("zeta", "https://repo.zeta.example/maven"));

    private TestRepositories repositories;
    private FakeBlobStore blobStore;
    private Resolver resolver;
    private Generator generator;

    @BeforeEach
    void setUp() {
        repositories = new TestRepositories();
        byte[] templateArchive = DeterministicZip.build(templateFiles());
        byte[] providerArchive = DeterministicZip.build(providerFiles());
        repositories.installTemplate(TestRepositories.templateRecordWithDigest(
                templateManifest(), dev.forgex.common.hash.Sha256.hex(templateArchive), "templates/1.0.0.zip"));
        repositories.installProvider(TestRepositories.providerRecordWithDigest(
                providerManifest(), dev.forgex.common.hash.Sha256.hex(providerArchive), "providers/1.0.0.zip"));
        blobStore = new FakeBlobStore();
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
                () -> new DependencyMirrors(MIRRORS));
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

    @Test
    void freezesMirrorsIntoThePlanAndInjectsThemIntoPomAndGradle() {
        ResolutionOutcome outcome = resolver.resolve(spec(), false);
        assertThat(outcome.status()).isNotEqualTo("blocked");
        assertThat(outcome.plan().path("dependencyMirrors")).hasSize(2);
        assertThat(outcome.plan().path("dependencyMirrors").get(0).path("id").asText())
                .isEqualTo("acme");

        GeneratedProject project = generator.generate(outcome.plan());
        String pom = text(project.files().get("pom.xml"));
        assertThat(pom).contains("<repositories>").contains("<pluginRepositories>");
        assertThat(pom)
                .contains("<id>acme</id>")
                .contains("<url>https://repo.acme.example/repository/maven-public</url>");
        assertThat(pom).contains("<id>zeta</id>").contains("<url>https://repo.zeta.example/maven</url>");
        assertThat(pom.indexOf("<repositories>")).isLessThan(pom.indexOf("<build>"));
        assertThat(pom.indexOf("<id>acme</id>")).isLessThan(pom.indexOf("<id>zeta</id>"));

        String gradle = text(project.files().get("build.gradle"));
        assertThat(gradle).contains("maven { url = uri(\"https://repo.acme.example/repository/maven-public\") }");
        assertThat(gradle).contains("maven { url = uri(\"https://repo.zeta.example/maven\") }");
        assertThat(gradle.indexOf("repo.acme.example")).isLessThan(gradle.indexOf("mavenCentral()"));
        // Deterministic: a second generation yields byte-identical output.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(project.zip());
    }

    @Test
    void plansWithoutMirrorsStayUnchanged() {
        Resolver plain = new Resolver(
                repositories.templateRepository(),
                repositories.providerRepository(),
                repositories.capabilityRepository(),
                repositories.compatibilityRepository(),
                new dev.forgex.common.id.UlidIdGenerator(),
                java.time.Clock.systemUTC(),
                "0.1.0-SNAPSHOT");
        ResolutionOutcome outcome = plain.resolve(spec(), false);
        assertThat(outcome.plan().has("dependencyMirrors")).isFalse();
        GeneratedProject project = generator.generate(outcome.plan());
        assertThat(text(project.files().get("pom.xml"))).doesNotContain("<repositories>");
        assertThat(text(project.files().get("build.gradle"))).doesNotContain("repo.acme.example");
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
                "Mirror fixture.",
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

    private static String templateManifest() {
        return """
                {"id":"org.example.template","version":"1.0.0","schemaVersion":"1","name":"Mirror Template",
                 "description":"Mirror fixture template.","license":"Apache-2.0","projectKind":"spring-boot-web",
                 "minimumForgeXVersion":"0.1.0","buildSystems":["maven","gradle"],
                 "compatibility":{"java":["21"]},"parametersSchema":"schemas/parameters.schema.json",
                 "providesCapabilities":[],"dependencies":[],"files":[
                   {"source":"files/pom.xml.ftl","target":"pom.xml","strategy":"create"},
                   {"source":"files/build.gradle.ftl","target":"build.gradle","strategy":"create"}
                 ],"slots":[{"id":"deps","kind":"maven-dependencies","target":"pom.xml","merge":"structured-merge"},
                            {"id":"gradle-deps","kind":"maven-dependencies","target":"build.gradle","merge":"structured-merge"}]}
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
        files.put("files/build.gradle.ftl", """
                plugins {
                    id 'java'
                }
                repositories {
                    mavenCentral()
                }
                dependencies {
                    // FORGEX_DEPENDENCIES
                }
                """.getBytes(StandardCharsets.UTF_8));
        return files;
    }

    private static String providerManifest() {
        return """
                {"id":"org.example.mirror-provider","version":"1.0.0","schemaVersion":"1","name":"Mirror Provider",
                 "description":"Mirror fixture provider.","license":"Apache-2.0","category":"integration",
                 "minimumForgeXVersion":"0.1.0","capabilities":[],"generation":{"contributions":[],"scaffolding":[]}}
                """;
    }

    private static Map<String, byte[]> providerFiles() {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("provider.yaml", providerManifest().getBytes(StandardCharsets.UTF_8));
        files.put("README.md", "provider".getBytes(StandardCharsets.UTF_8));
        return files;
    }

    /** Minimal in-memory blob store (mirrors GeneratorTest). */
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
