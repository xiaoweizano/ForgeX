package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.forgex.core.generator.GeneratedProject;
import dev.forgex.core.generator.Generator;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.ImportCommand;
import dev.forgex.core.packages.PackageImportService;
import dev.forgex.core.packages.PackageInvalidException;
import dev.forgex.core.packages.PackageLifecycleService;
import dev.forgex.core.packages.PackageSourceType;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.resolver.ProjectSpec;
import dev.forgex.core.resolver.Resolver;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * V3.3 opt-in Docker deployment provider (ADR-047): the {@code root-files} slot lets a provider
 * contribute project-root deployment files rendered from the plan's build system; nothing is
 * generated unless the docker capability is selected.
 */
@SpringBootTest
class DockerDeployProviderIntegrationTest {

    private static final String PROVIDER_ID = "org.forgex.deploy.docker";
    private static final Path TEST_ROOT = createTestRoot();

    @Autowired
    PackageImportService importService;

    @Autowired
    PackageLifecycleService lifecycleService;

    @Autowired
    Resolver resolver;

    @Autowired
    Generator generator;

    @Autowired
    ObjectMapper objectMapper;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("forgex.storage.root", () -> TEST_ROOT.resolve("data").toString());
        registry.add(
                "spring.datasource.url",
                () -> "jdbc:sqlite:"
                        + TEST_ROOT
                                .resolve("data/forgex.db")
                                .toAbsolutePath()
                                .toString()
                                .replace('\\', '/')
                        + "?busy_timeout=5000&foreign_keys=true");
        registry.add("forgex.runtime.mode", () -> "local");
    }

    @Test
    void rendersMavenSpringBootDockerfileWithConfiguredPort() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-web");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/deploy-docker");

        ObjectNode spec = (ObjectNode) loadSpec("spring-boot-web-docker.yaml");
        ((ObjectNode) spec.path("parameters")).put("serverPort", 9090);
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isIn("valid", "warning");
        assertThat(outcome.plan()).isNotNull();

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet()).contains("Dockerfile", ".dockerignore", "docker-compose.yml", "README.md");

        String dockerfile = text(files.get("Dockerfile"));
        assertThat(dockerfile)
                .contains("FROM maven:3.9-eclipse-temurin-21 AS build")
                .contains("COPY pom.xml .")
                .contains("RUN mvn -q -B -ntp -DskipTests package")
                .contains("FROM eclipse-temurin:21-jre")
                .contains("COPY --from=build /workspace/target/*.jar app.jar")
                .contains("USER app")
                .contains("EXPOSE 9090")
                .contains("HEALTHCHECK")
                .contains("exec 3<>/dev/tcp/127.0.0.1/9090")
                .contains("ENTRYPOINT [\"java\", \"-jar\", \"app.jar\"]");
        assertThat(text(files.get("docker-compose.yml")))
                .contains("build: .")
                .contains("- \"9090:9090\"")
                .contains("JAVA_OPTS");
        assertThat(text(files.get(".dockerignore")))
                .contains(".git")
                .contains("target")
                .contains(".forgex-backup");
        assertThat(text(files.get("README.md")))
                .contains("## Container deployment")
                .contains("docker build -t docker-web .");

        // Deterministic: the same plan renders a byte-identical archive.
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());
    }

    @Test
    void rendersGradleDockerfileAndStaysAbsentWithoutTheCapability() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-web-gradle");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/deploy-docker");

        // Opt-in: without the docker capability selection no deployment files are generated.
        ObjectNode plain = (ObjectNode) loadSpec("spring-boot-web-gradle.yaml");
        var plainOutcome = resolver.resolve(ProjectSpec.parse(plain), false);
        assertThat(plainOutcome.status())
                .as("diagnostics: %s", plainOutcome.diagnostics())
                .isIn("valid", "warning");
        assertThat(generator.generate(plainOutcome.plan()).files())
                .doesNotContainKeys("Dockerfile", ".dockerignore", "docker-compose.yml");

        ObjectNode spec = (ObjectNode) loadSpec("spring-boot-web-gradle.yaml");
        addDockerCapability(spec);
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isIn("valid", "warning");

        String dockerfile = text(generator.generate(outcome.plan()).files().get("Dockerfile"));
        assertThat(dockerfile)
                .contains("FROM gradle:8.14-jdk21 AS build")
                .contains("RUN gradle --no-daemon -q build -x test")
                .contains("COPY --from=build /workspace/build/libs/*.jar app.jar")
                .contains("EXPOSE 8080")
                .contains("HEALTHCHECK");
    }

    @Test
    void rendersGoDockerfileWithHttpHealthcheck() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/go-http-service");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/deploy-docker");

        ObjectNode spec = (ObjectNode) loadSpec("go-http-service.yaml");
        addDockerCapability(spec);
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isIn("valid", "warning");
        assertThat(outcome.plan()).isNotNull();

        Map<String, byte[]> files = generator.generate(outcome.plan()).files();
        String dockerfile = text(files.get("Dockerfile"));
        assertThat(dockerfile)
                .contains("FROM golang:1.22-alpine AS build")
                .contains("RUN go build -o /out/service .")
                .contains("FROM alpine:3.20")
                .contains("COPY --from=build /out/service /app/service")
                .contains("USER app")
                .contains("EXPOSE 8080")
                .contains("wget -q -O /dev/null http://127.0.0.1:8080/greet")
                .contains("ENTRYPOINT [\"/app/service\"]");
        assertThat(text(files.get("docker-compose.yml")))
                .contains("- \"8080:8080\"")
                .doesNotContain("JAVA_OPTS");
    }

    @Test
    void rendersDotnetPublishDockerfileForTheMinimalApiFamily() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/dotnet-web-api");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/deploy-docker");

        ObjectNode spec = (ObjectNode) loadSpec("dotnet-web-api.yaml");
        addDockerCapability(spec);
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isIn("valid", "warning");
        assertThat(outcome.plan()).isNotNull();

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet()).contains("Dockerfile", ".dockerignore", "docker-compose.yml", "README.md");
        String dockerfile = text(files.get("Dockerfile"));
        assertThat(dockerfile)
                .contains("FROM mcr.microsoft.com/dotnet/sdk:10.0 AS build")
                .contains("RUN dotnet publish -c Release -o /out --nologo")
                .contains("FROM mcr.microsoft.com/dotnet/aspnet:10.0")
                .contains("COPY --from=build /out .")
                .contains("ENV ASPNETCORE_URLS=http://0.0.0.0:8080")
                .contains("USER $APP_UID")
                .contains("EXPOSE 8080")
                .contains("HEALTHCHECK")
                .contains("exec 3<>/dev/tcp/127.0.0.1/8080")
                .contains("ENTRYPOINT [\"dotnet\", \"dotnet-service.dll\"]");
        assertThat(text(files.get("docker-compose.yml")))
                .contains("- \"8080:8080\"")
                .contains("ASPNETCORE_URLS: \"http://0.0.0.0:8080\"")
                .doesNotContain("JAVA_OPTS");
        assertThat(text(files.get(".dockerignore"))).contains("bin").contains("obj");
        assertThat(text(files.get("README.md")))
                .contains("docker build -t dotnet-service .")
                .contains("docker run --rm -p 8080:8080 dotnet-service");
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());
    }

    @Test
    void rendersNginxStaticSiteDockerfileForTheWebTypescriptFamily() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/web-typescript-app");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/deploy-docker");

        ObjectNode spec = (ObjectNode) loadSpec("web-typescript-app.yaml");
        addDockerCapability(spec);
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isIn("valid", "warning");
        assertThat(outcome.plan()).isNotNull();

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files.keySet()).contains("Dockerfile", ".dockerignore", "docker-compose.yml", "README.md");
        String dockerfile = text(files.get("Dockerfile"));
        assertThat(dockerfile)
                .contains("FROM node:22-alpine AS build")
                .contains("COPY package.json tsconfig.json index.html ./")
                .contains("RUN npm install --no-audit --no-fund --no-progress && npm run build")
                .contains("FROM nginxinc/nginx-unprivileged:1.27-alpine")
                .contains("COPY --from=build /workspace/index.html ./index.html")
                .contains("COPY --from=build /workspace/dist ./dist")
                .contains("EXPOSE 8080")
                .contains("HEALTHCHECK")
                .contains("http://127.0.0.1:8080/")
                .doesNotContain("ENTRYPOINT");
        assertThat(text(files.get("docker-compose.yml")))
                .contains("- \"8080:8080\"")
                .doesNotContain("JAVA_OPTS");
        assertThat(text(files.get("README.md")))
                .contains("docker build -t web-app .")
                .contains("docker run --rm -p 8080:8080 web-app");
        assertThat(generator.generate(outcome.plan()).zip()).isEqualTo(generated.zip());
    }

    @Test
    void rejectsRootFileTargetsThatEscapeTheProject() {
        for (String target : List.of("../Dockerfile", "/Dockerfile", "deploy\\\\..\\\\Dockerfile")) {
            Map<String, byte[]> files = new HashMap<>();
            files.put("provider.yaml", ("""
                    schemaVersion: "1"
                    id: org.forgex.test.deploy-escape
                    name: Escape
                    version: 1.0.0
                    description: Escaping root file targets must be rejected.
                    category: deployment
                    maintainers:
                      - name: Test
                    license: Apache-2.0
                    capabilities:
                      - id: docker
                        level: implementation
                        selection: primary
                        features: [dockerfile, healthcheck]
                    compatibility:
                      java: ["21"]
                      buildTools:
                        - id: maven
                          versions: ["3.9.x"]
                    generation:
                      templateRoot: templates
                      contributions:
                        - slot: deploy
                          source: templates/Dockerfile.ftl
                          target: "%s"
                          strategy: create
                    minimumForgeXVersion: ">=2.7.0 <3.0.0"
                    """).formatted(target).getBytes(StandardCharsets.UTF_8));
            files.put("templates/Dockerfile.ftl", "FROM scratch\n".getBytes(StandardCharsets.UTF_8));
            byte[] archive = DeterministicZip.build(files);

            Throwable error = catchThrowable(() -> importService.importPackage(new ImportCommand(
                    PackageType.PROVIDER, archive, null, PackageSourceType.UPLOAD, null, null, "test", null, false)));

            assertThat(error).as("target %s", target).isInstanceOf(PackageInvalidException.class);
            PackageInvalidException invalid = (PackageInvalidException) error;
            assertThat(invalid.report().diagnostics())
                    .as("target %s", target)
                    .anySatisfy(diagnostic -> assertThat(diagnostic.field() + " " + diagnostic.message())
                            .contains("target"));
        }
    }

    private static void addDockerCapability(ObjectNode spec) {
        ArrayNode capabilities = spec.putArray("capabilities");
        ObjectNode selection = capabilities.addObject();
        selection.put("capability", "docker");
        selection.put("selection", "primary");
        selection.putObject("provider").put("id", PROVIDER_ID).put("versionRange", "1.0.0");
    }

    private JsonNode loadSpec(String fixture) throws IOException {
        return objectMapper.readTree(objectMapper.writeValueAsString(
                new org.yaml.snakeyaml.Yaml().load(Files.readString(repo("examples/projects/" + fixture)))));
    }

    private void importAndEnable(PackageType type, String directory) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        Path root = repo(directory);
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(Files::isRegularFile).forEach(file -> {
                try {
                    files.put(root.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        byte[] archive = DeterministicZip.build(files);
        var result = importService.importPackage(
                new ImportCommand(type, archive, null, PackageSourceType.UPLOAD, null, null, "test", null, false));
        assertThat(result.record().validationStatus().name())
                .as("validation: %s", result.report().diagnostics())
                .isEqualTo("VALID");
        lifecycleService.enable(
                type, result.record().packageId(), result.record().version(), "test", null);
    }

    private static Path repo(String relative) {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, relative).toAbsolutePath().normalize();
    }

    private static String text(byte[] content) {
        return new String(content, StandardCharsets.UTF_8);
    }

    private static Path createTestRoot() {
        try {
            Path root = Files.createTempDirectory("forgex-docker-deploy-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create integration test storage", e);
        }
    }
}
