package dev.forgex.core.generator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.Json;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.ports.PackageBlobStore;
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import dev.forgex.core.resolver.Resolver.ResolutionOutcome;
import dev.forgex.core.resolver.TestRepositories;
import dev.forgex.core.validator.ArchiveInspector;
import dev.forgex.core.validator.ArchiveLimits;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * End-to-end core test: resolver plan → generator render → deterministic ZIP, using the example
 * template/provider manifests and the bundled catalogs.
 */
class GeneratorTest {

    private TestRepositories repositories;
    private FakeBlobStore blobStore;
    private Resolver resolver;
    private Generator generator;

    @BeforeEach
    void setUp() {
        repositories = new TestRepositories();
        byte[] templateArchive = DeterministicZip.build(templateArchiveFiles());
        byte[] providerArchive = DeterministicZip.build(providerArchiveFiles());
        repositories.installTemplate(TestRepositories.templateRecordWithDigest(
                templateManifest(), dev.forgex.common.hash.Sha256.hex(templateArchive), "templates/1.0.0.zip"));
        repositories.installProvider(TestRepositories.providerRecordWithDigest(
                providerManifest("1.0.0"), dev.forgex.common.hash.Sha256.hex(providerArchive), "providers/1.0.0.zip"));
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
                "0.1.0-SNAPSHOT");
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
    void rendersPlanIntoDeterministicProjectZip() {
        ResolutionOutcome outcome = resolver.resolve(spec(), false);
        assertThat(outcome.status()).isEqualTo("warning");
        JsonNode plan = outcome.plan();
        assertThat(plan).isNotNull();

        GeneratedProject first = generator.generate(plan);

        assertThat(first.files())
                .containsKeys(
                        "pom.xml",
                        ".gitignore",
                        "src/main/java/com/acme/demo/Application.java",
                        "src/main/resources/application.yml",
                        "src/main/java/com/acme/demo/auth/SaTokenAuthenticationConfig.java",
                        "README.md");

        String pom = text(first.files().get("pom.xml"));
        assertThat(pom).contains("<artifactId>spring-boot-starter-parent</artifactId>");
        assertThat(pom).contains("<version>3.5.16</version>");
        assertThat(pom).contains("<artifactId>sa-token-spring-boot3-starter</artifactId>");
        assertThat(pom).contains("<version>1.46.0</version>");

        String yml = text(first.files().get("src/main/resources/application.yml"));
        assertThat(yml).contains("acme-token");
        assertThat(yml).contains("sa-token:");

        // The config-properties slot merges base keys with the provider fragment, keys sorted.
        String props = text(first.files().get("src/main/resources/application.properties"));
        assertThat(props).contains("server.port=8080");
        assertThat(props).contains("spring.application.name=demo-service");
        assertThat(props).contains("sa-token.enabled=true");
        assertThat(props).contains("sa-token.token-name=acme-token");
        assertThat(props.indexOf("sa-token.enabled")).isLessThan(props.indexOf("server.port"));

        String config = text(first.files().get("src/main/java/com/acme/demo/auth/SaTokenAuthenticationConfig.java"));
        assertThat(config).contains("package com.acme.demo.auth;");
        assertThat(config).contains("SaInterceptor");

        String readme = text(first.files().get("README.md"));
        assertThat(readme).contains("forgex:begin:org.forgex.auth.sa-token");
        assertThat(readme).contains("forgex:end:org.forgex.auth.sa-token");

        String gitignore = text(first.files().get(".gitignore"));
        assertThat(gitignore).contains("target/");

        JsonNode report = first.report();
        assertThat(report.path("planHash").asText())
                .isEqualTo(plan.path("planHash").asText());
        assertThat(report.path("files").size()).isEqualTo(first.files().size());

        // Determinism: same plan → byte-identical ZIP.
        GeneratedProject second = generator.generate(plan);
        assertThat(second.zip()).isEqualTo(first.zip());
        assertThat(second.zipSha256()).isEqualTo(first.zipSha256());

        // ZIP contains the report entry.
        Map<String, byte[]> entries = unzip(first.zip());
        assertThat(entries).containsKey(Generator.REPORT_PATH);
    }

    @Test
    void invalidProviderConfigurationBlocksGeneration() {
        ResolutionOutcome outcome = resolver.resolve(specWithConfig(Map.of("tokenName", "bad name!")), false);
        assertThat(outcome.status()).isEqualTo("warning");
        JsonNode plan = outcome.plan();
        assertThat(plan).isNotNull();

        assertThatThrownBy(() -> generator.generate(plan))
                .isInstanceOf(GenerationException.class)
                .hasMessageContaining("Configuration for 'org.forgex.auth.sa-token' is invalid");
    }

    @Test
    void templateProviderFileCollisionBlocksGeneration() {
        // A provider version that contributes a file at a path the template already creates.
        String manifest = providerManifest("1.0.1")
                .replace(
                        "\"target\": \"${packagePath}/auth/SaTokenAuthenticationConfig.java\"",
                        "\"target\": \"${packagePath}/Application.java\"");
        Map<String, byte[]> providerFiles = providerArchiveFiles();
        providerFiles.put("provider.yaml", manifest.getBytes(StandardCharsets.UTF_8));
        byte[] archive = DeterministicZip.build(providerFiles);
        repositories.installProvider(TestRepositories.providerRecordWithDigest(
                manifest, dev.forgex.common.hash.Sha256.hex(archive), "providers/1.0.1.zip"));
        blobStore.put("providers/1.0.1.zip", archive);

        ProjectSpec spec = new ProjectSpec(
                "org.forgex.template.spring-boot-web",
                ">=1.0.0 <2.0.0",
                "com.acme",
                "collision-demo",
                "Collision Demo",
                null,
                "com.acme.collision",
                "0.1.0-SNAPSHOT",
                "21",
                "maven",
                null,
                List.of(new ProjectSpec.CapabilitySelection(
                        "authentication",
                        "primary",
                        "org.forgex.auth.sa-token",
                        ">=1.0.0 <2.0.0",
                        Json.mapper().createObjectNode())),
                Json.mapper().createObjectNode(),
                null,
                true,
                List.of());

        ResolutionOutcome outcome = resolver.resolve(spec, false);
        System.out.println(
                "DIAGS=" + outcome.diagnostics().stream().map(d -> d.code()).toList() + " status=" + outcome.status());
        assertThat(outcome.isBlocked()).isTrue();
        assertThat(outcome.plan()).isNull();
        assertThat(outcome.diagnostics().stream()
                        .map(dev.forgex.core.resolver.PlanDiagnostic::code)
                        .toList())
                .contains("OUTPUT_COLLISION");
    }

    // ------------------------------------------------------------------ fixtures

    private static ProjectSpec spec() {
        return specWithConfig(Map.of("tokenName", "acme-token"));
    }

    private static ProjectSpec specWithConfig(Map<String, Object> configuration) {
        ObjectNode configNode = Json.mapper().createObjectNode();
        configuration.forEach((key, value) -> configNode.put(key, String.valueOf(value)));
        return new ProjectSpec(
                "org.forgex.template.spring-boot-web",
                "1.0.0",
                "com.acme",
                "demo-service",
                "Demo Service",
                "Reference fixture.",
                "com.acme.demo",
                "0.1.0-SNAPSHOT",
                "21",
                "maven",
                null,
                List.of(new ProjectSpec.CapabilitySelection(
                        "authentication", "primary", "org.forgex.auth.sa-token", "1.0.0", configNode)),
                Json.mapper().createObjectNode(),
                null,
                true,
                List.of("CAPABILITY_FEATURE_GAP"));
    }

    private static String templateManifest() {
        return """
            {
              "schemaVersion": "1",
              "id": "org.forgex.template.spring-boot-web",
              "name": "Spring Boot Web",
              "version": "1.0.0",
              "description": "Baseline Spring Boot web template.",
              "license": "Apache-2.0",
              "projectKind": "spring-boot-web",
              "buildSystems": ["maven"],
              "providesCapabilities": ["web"],
              "requiredCapabilities": [],
              "parametersSchema": "schemas/parameters.schema.json",
              "dependencies": [
                {"groupId": "org.springframework.boot", "artifactId": "spring-boot-starter-web", "versionRef": "spring-boot-starter-web"},
                {"groupId": "org.springframework.boot", "artifactId": "spring-boot-starter-test", "versionRef": "spring-boot-starter-test", "scope": "test"}
              ],
              "files": [
                {"source": "files/pom.xml.ftl", "target": "pom.xml", "strategy": "create"},
                {"source": "files/.gitignore", "target": ".gitignore", "strategy": "create"},
                {"source": "files/src/main/java/Application.java.ftl", "target": "src/main/java/${packagePath}/Application.java", "strategy": "create"},
                {"source": "files/src/main/resources/application.yml.ftl", "target": "src/main/resources/application.yml", "strategy": "create"},
                {"source": "files/src/main/resources/application.properties.ftl", "target": "src/main/resources/application.properties", "strategy": "create"},
                {"source": "files/README.md.ftl", "target": "README.md", "strategy": "create"}
              ],
              "slots": [
                {"id": "dependencies", "kind": "maven-dependencies", "target": "pom.xml", "merge": "structured-merge"},
                {"id": "application-config", "kind": "config-yaml", "target": "src/main/resources/application.yml", "merge": "structured-merge"},
                {"id": "application-config-properties", "kind": "config-properties", "target": "src/main/resources/application.properties", "merge": "structured-merge"},
                {"id": "source", "kind": "files", "targetRoot": "src/main/java", "merge": "create"},
                {"id": "documentation", "kind": "documentation", "target": "README.md", "merge": "append-block"}
              ],
              "compatibility": {"java": ["21"], "buildTools": [{"id": "maven", "versions": ["3.9.x"]}]},
              "minimumForgeXVersion": ">=0.1.0 <1.0.0"
            }
            """;
    }

    private static String providerManifest(String version) {
        return """
            {
              "schemaVersion": "1",
              "id": "org.forgex.auth.sa-token",
              "name": "Sa-Token Authentication",
              "version": "%s",
              "description": "Example Sa-Token provider.",
              "category": "identity",
              "license": "Apache-2.0",
              "capabilities": [
                {"id": "authentication", "level": "implementation", "selection": "primary",
                 "features": ["token-validation", "session-management"], "configurationRequired": true}
              ],
              "requires": [{"capability": "web"}],
              "dependencies": [
                {"groupId": "cn.dev33", "artifactId": "sa-token-spring-boot3-starter", "versionRef": "sa-token"}
              ],
              "compatibility": {
                "java": ["21"],
                "buildTools": [{"id": "maven", "versions": ["3.9.x"]}],
                "templates": [{"id": "org.forgex.template.spring-boot-web", "versions": [">=1.0.0 <2.0.0"]}]
              },
              "configurationSchema": "schemas/configuration.schema.json",
              "generation": {
                "templateRoot": "templates",
                "contributions": [
                  {"slot": "application-config", "source": "templates/config/sa-token.yml.ftl", "strategy": "structured-merge"},
                  {"slot": "application-config-properties", "source": "templates/config/sa-token.properties.ftl", "strategy": "structured-merge"},
                  {"slot": "source", "source": "templates/source/SaTokenAuthenticationConfig.java.ftl", "target": "${packagePath}/auth/SaTokenAuthenticationConfig.java", "strategy": "create"},
                  {"slot": "documentation", "source": "templates/documentation/README.snippet.md.ftl", "strategy": "append-block"}
                ]
              },
              "minimumForgeXVersion": ">=0.1.0 <1.0.0"
            }
            """.formatted(version);
    }

    private static Map<String, byte[]> templateArchiveFiles() {
        Map<String, byte[]> files = new HashMap<>();
        files.put("template.yaml", templateManifest().getBytes(StandardCharsets.UTF_8));
        files.put("schemas/parameters.schema.json", """
            {"type":"object","additionalProperties":false,"properties":{
              "serverPort":{"type":"integer","minimum":1024,"maximum":65535,"default":8080}}}
            """.getBytes(StandardCharsets.UTF_8));
        files.put("files/pom.xml.ftl", POM_TEMPLATE.getBytes(StandardCharsets.UTF_8));
        files.put("files/.gitignore", "target/\n".getBytes(StandardCharsets.UTF_8));
        files.put(
                "files/src/main/java/Application.java.ftl",
                "package ${project.packageName};\n\npublic class Application {}\n".getBytes(StandardCharsets.UTF_8));
        files.put(
                "files/src/main/resources/application.yml.ftl",
                "server:\n  port: ${parameters.serverPort}\n".getBytes(StandardCharsets.UTF_8));
        files.put(
                "files/src/main/resources/application.properties.ftl",
                "server.port=${parameters.serverPort}\nspring.application.name=${project.artifactId}\n"
                        .getBytes(StandardCharsets.UTF_8));
        files.put("files/README.md.ftl", "# ${project.name}\n".getBytes(StandardCharsets.UTF_8));
        return files;
    }

    private static final String POM_TEMPLATE = """
            <?xml version="1.0" encoding="UTF-8"?>
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <modelVersion>4.0.0</modelVersion>
              <parent>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-starter-parent</artifactId>
                <version>${springBootVersion}</version>
              </parent>
              <groupId>${project.groupId}</groupId>
              <artifactId>${project.artifactId}</artifactId>
              <version>${project.version}</version>
              <properties>
                <java.version>${javaVersion}</java.version>
              </properties>
              <build><plugins><plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
              </plugin></plugins></build>
            </project>
            """;

    private static Map<String, byte[]> providerArchiveFiles() {
        Map<String, byte[]> files = new HashMap<>();
        files.put("provider.yaml", providerManifest("1.0.0").getBytes(StandardCharsets.UTF_8));
        files.put("schemas/configuration.schema.json", """
            {"type":"object","additionalProperties":false,"properties":{
              "tokenName":{"type":"string","pattern":"^[A-Za-z0-9_-]{1,32}$","default":"forge-token"},
              "timeoutSeconds":{"type":"integer","minimum":300,"maximum":2592000,"default":86400}}}
            """.getBytes(StandardCharsets.UTF_8));
        files.put(
                "templates/config/sa-token.yml.ftl",
                "sa-token:\n  token-name: ${config.tokenName}\n  timeout: ${config.timeoutSeconds}\n"
                        .getBytes(StandardCharsets.UTF_8));
        files.put(
                "templates/config/sa-token.properties.ftl",
                "sa-token.enabled=true\nsa-token.token-name=${config.tokenName}\n".getBytes(StandardCharsets.UTF_8));
        files.put(
                "templates/source/SaTokenAuthenticationConfig.java.ftl",
                "package ${project.packageName}.auth;\n\nimport cn.dev33.satoken.interceptor.SaInterceptor;\n"
                        .getBytes(StandardCharsets.UTF_8));
        files.put(
                "templates/documentation/README.snippet.md.ftl",
                "Sa-Token protects /api/** routes.\n".getBytes(StandardCharsets.UTF_8));
        return files;
    }

    private static String text(byte[] content) {
        return new String(content, StandardCharsets.UTF_8);
    }

    private static Map<String, byte[]> unzip(byte[] zip) {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (var stream = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            java.util.zip.ZipEntry entry;
            while ((entry = stream.getNextEntry()) != null) {
                entries.put(entry.getName(), stream.readAllBytes());
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        return entries;
    }

    private static final class FakeBlobStore implements PackageBlobStore {

        private final Map<String, byte[]> blobs = new LinkedHashMap<>();

        void put(String key, byte[] content) {
            blobs.put(key, content);
        }

        @Override
        public String store(PackageType type, byte[] content) {
            String key = type.apiName() + "s/" + java.util.UUID.randomUUID() + ".zip";
            blobs.put(key, content);
            return key;
        }

        @Override
        public byte[] read(PackageType type, String storageKey) {
            byte[] content = blobs.get(storageKey);
            if (content == null) {
                throw new IllegalStateException("Unknown blob: " + storageKey);
            }
            return content;
        }
    }
}
