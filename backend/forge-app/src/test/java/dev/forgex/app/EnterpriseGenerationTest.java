package dev.forgex.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.forgex.core.generator.GeneratedProject;
import dev.forgex.core.generator.Generator;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.ImportCommand;
import dev.forgex.core.packages.PackageImportService;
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
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Imports the enterprise example packages, resolves the JPA + Sa-Token fixture and renders it.
 * Writes the ZIP under target/ so a real Maven build can be run against it.
 */
@SpringBootTest
class EnterpriseGenerationTest {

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
        registry.add(
                "forgex.storage.root", () -> createTestRoot().resolve("data").toString());
        registry.add("spring.datasource.url", () -> sqliteUrl(createTestRoot().resolve("data/forgex.db")));
        registry.add("forgex.runtime.mode", () -> "local");
    }

    @Test
    void generatesJpaProjectWithFullSaTokenAuthentication() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-jpa");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/sa-token-full");

        JsonNode spec = objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml()
                .load(Files.readString(repo("examples/projects/spring-boot-jpa-sa-token.yaml")))));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("warning");
        assertThat(outcome.plan()).isNotNull();

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files)
                .containsKeys(
                        "pom.xml",
                        "src/main/java/com/acme/secure/Application.java",
                        "src/main/java/com/acme/secure/auth/SaTokenLoginController.java",
                        "src/main/java/com/acme/secure/auth/SaTokenAccountService.java",
                        "src/main/java/com/acme/secure/auth/SaTokenAccountBootstrap.java",
                        "src/main/resources/application.yml");
        String pom = text(files.get("pom.xml"));
        assertThat(pom)
                .contains(
                        "spring-boot-starter-data-jpa",
                        "sa-token-spring-boot3-starter",
                        "spring-security-crypto",
                        "h2");
        String login = text(files.get("src/main/java/com/acme/secure/auth/SaTokenLoginController.java"));
        assertThat(login).contains("StpUtil.login", "StpUtil.logout", "RequestMapping(\"/api/auth\")", "\"/login\"");
        assertThat(login).doesNotContain("TODO");

        Path zipOut = Paths.get("target", "generated-enterprise-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Enterprise project ZIP written to " + zipOut);
    }

    @Test
    void generatesMybatisProjectWithRbacAndDataScope() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-mybatis");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/sa-token-mybatis");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/rbac-mybatis-plus");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/data-scope-mybatis-plus");

        JsonNode spec = objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml()
                .load(Files.readString(repo("examples/projects/spring-boot-mybatis-sa-token-rbac.yaml")))));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("warning");
        assertThat(outcome.plan()).isNotNull();

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files)
                .containsKeys(
                        "pom.xml",
                        "src/main/java/com/acme/scoped/Application.java",
                        "src/main/java/com/acme/scoped/auth/SaTokenLoginController.java",
                        "src/main/java/com/acme/scoped/rbac/RbacService.java",
                        "src/main/java/com/acme/scoped/rbac/RbacStpInterface.java",
                        "src/main/java/com/acme/scoped/rbac/RbacAdminController.java",
                        "src/main/java/com/acme/scoped/datascope/DataScopeConditionBuilder.java",
                        "src/main/java/com/acme/scoped/datascope/MybatisPlusDataScopeConfig.java",
                        "src/main/resources/schema-rbac.sql",
                        "src/main/resources/schema-sa-token.sql",
                        "src/test/java/com/acme/scoped/datascope/DataScopeStrategiesTest.java");
        String pom = text(files.get("pom.xml"));
        assertThat(pom)
                .contains(
                        "mybatis-plus-spring-boot3-starter",
                        "mybatis-plus-jsqlparser",
                        "sa-token-spring-boot3-starter",
                        "spring-security-crypto");
        // Mappers register through auto-configuration: the entry point must not pin a mapper package.
        String application = text(files.get("src/main/java/com/acme/scoped/Application.java"));
        assertThat(application).doesNotContain("MapperScan");
        // Provider schemas are wired into SQL initialization next to the template schema.
        String config = text(files.get("src/main/resources/application.yml"));
        assertThat(config)
                .contains(
                        "schema-locations",
                        "classpath:schema.sql",
                        "classpath:schema-rbac.sql",
                        "classpath:schema-sa-token.sql");
        String builder = text(files.get("src/main/java/com/acme/scoped/datascope/DataScopeConditionBuilder.java"));
        assertThat(builder).contains("OWN_RECORDS", "DataScopeContext.Scope", "failClosed");
        assertThat(builder).doesNotContain("TODO");
        String strategiesTest = text(files.get("src/test/java/com/acme/scoped/datascope/DataScopeStrategiesTest.java"));
        assertThat(strategiesTest)
                .contains(
                        "allDataSeesEveryRow",
                        "currentDepartmentRestrictsToOneDepartment",
                        "departmentAndDescendantsIncludesDescendants",
                        "explicitDepartmentsRestrictsToTheGivenSet",
                        "ownRecordsRestrictsToTheAccount",
                        "missingScopeFailsClosed");

        Path zipOut = Paths.get("target", "generated-mybatis-rbac-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Enterprise MyBatis project ZIP written to " + zipOut);
    }

    @Test
    void generatesJavaBasicProjectWithoutFrameworkDependencies() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/java-basic");

        JsonNode spec = objectMapper.readTree(objectMapper.writeValueAsString(
                new org.yaml.snakeyaml.Yaml().load(Files.readString(repo("examples/projects/java-basic.yaml")))));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        // The java-basic family is declared but not yet build-verified in the compatibility catalog;
        // the resolver reports the unverified-family warning until the acceptance build is recorded.
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("warning");
        assertThat(outcome.plan()).isNotNull();

        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        assertThat(files)
                .containsKeys(
                        "pom.xml",
                        "src/main/java/com/acme/basic/Main.java",
                        "src/test/java/com/acme/basic/MainTest.java",
                        "README.md");
        String pom = text(files.get("pom.xml"));
        // No framework: no Spring parent, no Spring dependencies anywhere in the POM.
        assertThat(pom).doesNotContain("spring-boot");
        assertThat(pom).contains("maven.compiler.release");
        assertThat(pom).contains("<artifactId>junit-jupiter</artifactId>");
        String main = text(files.get("src/main/java/com/acme/basic/Main.java"));
        assertThat(main).startsWith("package com.acme.basic;");
        assertThat(main).contains("public static void main");
        assertThat(main).doesNotContain("TODO");
        String test = text(files.get("src/test/java/com/acme/basic/MainTest.java"));
        assertThat(test).contains("org.junit.jupiter.api.Test");

        Path zipOut = Paths.get("target", "generated-java-basic-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("Java Basic project ZIP written to " + zipOut);
    }

    @Test
    void generatesMybatisProjectWithMysqlDatabaseProfile() throws Exception {
        importAndEnable(PackageType.TEMPLATE, "examples/packages/templates/spring-boot-mybatis");
        importAndEnable(PackageType.PROVIDER, "examples/packages/providers/sa-token-mybatis");

        JsonNode spec = objectMapper.readTree(objectMapper.writeValueAsString(new org.yaml.snakeyaml.Yaml()
                .load(Files.readString(repo("examples/projects/spring-boot-mybatis-mysql.yaml")))));
        var outcome = resolver.resolve(ProjectSpec.parse(spec), false);
        assertThat(outcome.status())
                .as("diagnostics: %s", outcome.diagnostics())
                .isEqualTo("warning");
        assertThat(outcome.plan()).isNotNull();
        GeneratedProject generated = generator.generate(outcome.plan());
        Map<String, byte[]> files = generated.files();
        String pom = text(files.get("pom.xml"));
        // Production driver is MySQL at runtime scope; H2 stays for the embedded test profile.
        assertThat(pom).contains("mysql-connector-j");
        assertThat(pom).contains("com.h2database");
        String config = text(files.get("src/main/resources/application.yml"));
        assertThat(config).contains("jdbc:mysql://");
        assertThat(config).doesNotContain("jdbc:h2:mem");
        // The test JVM always runs on the embedded H2 profile, regardless of the database parameter.
        assertThat(files).containsKey("src/test/resources/application-test.yml");
        String testConfig = text(files.get("src/test/resources/application-test.yml"));
        assertThat(testConfig).contains("jdbc:h2:mem");

        Path zipOut = Paths.get("target", "generated-mybatis-mysql-smoke.zip").toAbsolutePath();
        Files.createDirectories(zipOut.getParent());
        Files.write(zipOut, generated.zip());
        System.out.println("MyBatis-Plus MySQL project ZIP written to " + zipOut);
    }

    private void importAndEnable(PackageType type, String directory) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        Path root = repo(directory);
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(Files::isRegularFile).forEach(file -> {
                try {
                    String relative = root.relativize(file).toString().replace('\\', '/');
                    files.put(relative, Files.readAllBytes(file));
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
            Path root = Files.createTempDirectory("forgex-enterprise-it-");
            Files.createDirectories(root.resolve("data"));
            return root;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create test storage", e);
        }
    }

    private static String sqliteUrl(Path database) {
        return "jdbc:sqlite:"
                + database.toAbsolutePath().toString().replace('\\', '/')
                + "?busy_timeout=5000&foreign_keys=true";
    }
}
