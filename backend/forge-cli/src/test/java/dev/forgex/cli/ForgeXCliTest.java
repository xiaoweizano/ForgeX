package dev.forgex.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** CLI behaviour: exit codes, human/JSON reports, and validation of the shipped example packages. */
class ForgeXCliTest {

    @TempDir
    Path tempDir;

    @Test
    void validatesAShippedProviderDirectory() {
        Path provider = repo("examples/packages/providers/springdoc");
        Result result = run("validate", "--type", "provider", provider.toString());
        assertThat(result.exit).isZero();
        assertThat(result.out).contains("Result: VALID");
    }

    @Test
    void validatesAShippedTemplateZip() throws IOException {
        Path template = repo("examples/packages/templates/java-basic");
        Path zip = tempDir.resolve("java-basic.zip");
        Files.write(zip, dev.forgex.core.packages.DeterministicZip.build(directory(template)));

        Result result = run("validate", "--type", "template", zip.toString());
        assertThat(result.exit).isZero();
        assertThat(result.out).contains("type : template", "Result: VALID");
    }

    @Test
    void reportsInvalidPackagesWithExitCodeOne() throws IOException {
        Path broken = tempDir.resolve("broken");
        Files.createDirectories(broken);
        Files.writeString(
                broken.resolve("provider.yaml"),
                "schemaVersion: \"1\"\nid: org.example.broken\nversion: not-semver\n",
                StandardCharsets.UTF_8);

        Result result = run("validate", "--type", "provider", broken.toString());
        assertThat(result.exit).isEqualTo(1);
        assertThat(result.out).contains("Result: INVALID");
    }

    @Test
    void emitsAJsonReportForCi() {
        Path provider = repo("examples/packages/providers/caffeine");
        Result result = run("validate", "--type", "provider", "--json", provider.toString());
        assertThat(result.exit).isZero();
        assertThat(result.out).contains("\"valid\":true", "\"type\":\"provider\"");
    }

    @Test
    void usageErrorsExitWithTwo() {
        assertThat(run().exit).isEqualTo(2);
        assertThat(run("validate", "--type", "provider").exit).isEqualTo(2);
        assertThat(run("validate", "--type", "nonsense", "x.zip").exit).isEqualTo(2);
        assertThat(run("--help").exit).isZero();
    }

    @Test
    void hashPasswordPrintsAVerifiablePbkdf2Hash() {
        Result result = run("hash-password", "s3cret-value");
        assertThat(result.exit).isZero();
        String hash = result.out.trim();
        assertThat(hash).startsWith("pbkdf2$600000$");
        assertThat(dev.forgex.core.security.PasswordHashes.verify("s3cret-value", hash))
                .isTrue();
        assertThat(run("hash-password").exit).isEqualTo(2);
    }

    @Test
    void scaffoldedProviderValidatesAsIs() {
        Path target = tempDir.resolve("my-provider");

        Result scaffold = run("scaffold", "--type", "provider", "--id", "org.example.my-provider", target.toString());
        assertThat(scaffold.exit).isZero();
        assertThat(scaffold.out).contains("Scaffolded a provider starter kit", "org.example.my-provider");

        Result validation = run("validate", "--type", "provider", target.toString());
        assertThat(validation.exit).isZero();
        assertThat(validation.out).contains("Result: VALID");
    }

    @Test
    void scaffoldedTemplateValidatesAsIs() {
        Path target = tempDir.resolve("my-template");

        Result scaffold = run("scaffold", "--type", "template", "--id", "org.example.my-template", target.toString());
        assertThat(scaffold.exit).isZero();

        Result validation = run("validate", "--type", "template", target.toString());
        assertThat(validation.exit).isZero();
        assertThat(validation.out).contains("Result: VALID");
    }

    @Test
    void scaffoldNeverOverwritesAndRejectsBadInput() throws IOException {
        Path target = tempDir.resolve("occupied");
        Files.createDirectories(target);
        Files.writeString(target.resolve("keep.txt"), "existing", StandardCharsets.UTF_8);

        Result overwrite = run("scaffold", "--type", "provider", "--id", "org.example.provider", target.toString());
        assertThat(overwrite.exit).isEqualTo(2);
        assertThat(Files.exists(target.resolve("keep.txt"))).isTrue();

        assertThat(run(
                                "scaffold",
                                "--type",
                                "provider",
                                "--id",
                                "NOT-A-PACKAGE-ID",
                                tempDir.resolve("x").toString())
                        .exit)
                .isEqualTo(2);
        assertThat(run(
                                "scaffold",
                                "--type",
                                "template",
                                "--id",
                                "org.example.t",
                                "--project-kind",
                                "rails",
                                tempDir.resolve("z").toString())
                        .exit)
                .isEqualTo(2);
    }

    private static Map<String, byte[]> directory(Path root) throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (var walk = Files.walk(root)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                files.put(root.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
            }
        }
        return files;
    }

    private static Path repo(String relative) {
        String root = System.getProperty("forgex.repo.root", "../..");
        return Paths.get(root, relative).toAbsolutePath().normalize();
    }

    private static Result run(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int exit = ForgeXCli.run(
                args,
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Result(exit, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private record Result(int exit, String out, String err) {}
}
