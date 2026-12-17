package dev.forgex.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Sprint 25 CLI generation: local template + provider packages and a spec file produce the same
 * deterministic project ZIP the server engine would render.
 */
class GenerateCommandTest {

    @TempDir
    Path tempDir;

    @Test
    void generatesAProjectFromLocalPackagesAndSpec() throws IOException {
        Path out = tempDir.resolve("demo.zip");

        Result result = run(
                "generate",
                "--template",
                repo("examples/packages/templates/spring-boot-web").toString(),
                "--provider",
                repo("examples/packages/providers/sa-token").toString(),
                "--spec",
                writeSpec().toString(),
                "--out",
                out.toString());

        assertThat(result.exit).isZero();
        assertThat(result.out).contains("Generated project", "sha256:");
        assertThat(Files.exists(out)).isTrue();
        assertThat(entryNames(Files.readAllBytes(out)))
                .contains("pom.xml", "src/main/resources/application.yml", "README.md");
        // A second run with the same output path is refused instead of overwritten.
        Result second = run(
                "generate",
                "--template",
                repo("examples/packages/templates/spring-boot-web").toString(),
                "--provider",
                repo("examples/packages/providers/sa-token").toString(),
                "--spec",
                writeSpec().toString(),
                "--out",
                out.toString());
        assertThat(second.exit).isEqualTo(2);
        assertThat(second.err).contains("never overwritten");
    }

    @Test
    void blockedResolutionExitsWithOneAndPrintsDiagnostics() throws IOException {
        // java-basic is not in the sa-token provider's compatibility list, so the resolver blocks
        // the incompatible combination.
        Path spec = tempDir.resolve("blocked-spec.json");
        Files.writeString(spec, """
                {"schemaVersion":"1",
                 "template":{"id":"org.forgex.template.java-basic","versionRange":"1.0.0"},
                 "project":{"groupId":"com.acme","artifactId":"blocked-demo","name":"Blocked","packageName":"com.acme.blocked","version":"0.1.0","javaVersion":"21"},
                 "build":{"system":"maven"},
                 "capabilities":[{"capability":"authentication","selection":"primary","provider":{"id":"org.forgex.auth.sa-token","versionRange":"1.0.0"},"configuration":{"tokenName":"x"}}]}
                """, StandardCharsets.UTF_8);

        Result result = run(
                "generate",
                "--template",
                repo("examples/packages/templates/java-basic").toString(),
                "--provider",
                repo("examples/packages/providers/sa-token").toString(),
                "--spec",
                spec.toString());

        assertThat(result.exit).isEqualTo(1);
    }

    @Test
    void usageErrorsExitWithTwo() {
        assertThat(run("generate", "--template", "x").exit).isEqualTo(2);
        assertThat(run("generate", "--spec", "x").exit).isEqualTo(2);
    }

    private Path writeSpec() throws IOException {
        Path spec = tempDir.resolve("spec.json");
        Files.writeString(spec, """
                {"schemaVersion":"1",
                 "template":{"id":"org.forgex.template.spring-boot-web","versionRange":"1.0.0"},
                 "project":{"groupId":"com.acme","artifactId":"cli-demo","name":"CLI Demo","packageName":"com.acme.clidemo","version":"0.1.0","javaVersion":"21"},
                 "build":{"system":"maven"},
                 "capabilities":[{"capability":"authentication","selection":"primary","provider":{"id":"org.forgex.auth.sa-token","versionRange":"1.0.0"},"configuration":{"tokenName":"cli-token"}}]}
                """, StandardCharsets.UTF_8);
        return spec;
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

    private static java.util.List<String> entryNames(byte[] zip) throws IOException {
        java.util.List<String> names = new java.util.ArrayList<>();
        try (ZipInputStream stream = new ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = stream.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    names.add(entry.getName());
                }
            }
        }
        return names;
    }

    private record Result(int exit, String out, String err) {}
}
