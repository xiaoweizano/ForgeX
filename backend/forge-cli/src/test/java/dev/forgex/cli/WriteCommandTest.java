package dev.forgex.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import dev.forgex.agent.AgentCore;
import dev.forgex.agent.AgentMain;
import dev.forgex.core.packages.DeterministicZip;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

/** CLI-to-agent integration: a real agent process surface, driven by the CLI command. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WriteCommandTest {

    private static final String TOKEN = "cli-write-token";
    private static final byte[] ZIP =
            DeterministicZip.build(Map.of("pom.xml", "<project/>".getBytes(StandardCharsets.UTF_8)));

    @TempDir
    static Path tempDir;

    private HttpServer server;
    private String agentUrl;
    private Path workspace;
    private Path zipFile;

    @BeforeAll
    void startAgent() throws Exception {
        workspace = Files.createDirectories(tempDir.resolve("ws"));
        zipFile = tempDir.resolve("artifact.zip");
        Files.write(zipFile, ZIP);
        AgentCore core = new AgentCore(List.of(workspace.toString()), TOKEN, Clock.systemUTC());
        server = AgentMain.createServer(core, 0);
        server.start();
        agentUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterAll
    void stopAgent() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void previewsAndWritesNewFilesThroughTheAgent() throws Exception {
        Path target = Files.createDirectories(workspace.resolve("project-a"));

        Result preview = run(
                "write",
                "--agent",
                agentUrl,
                "--token",
                TOKEN,
                "--zip",
                zipFile.toString(),
                "--dir",
                target.toString(),
                "--preview");
        assertThat(preview.exit).isZero();
        assertThat(preview.out).contains("1 new", "0 conflict(s)");
        assertThat(Files.exists(target.resolve("pom.xml"))).isFalse();

        Result write = run(
                "write",
                "--agent",
                agentUrl,
                "--token",
                TOKEN,
                "--zip",
                zipFile.toString(),
                "--dir",
                target.toString());
        assertThat(write.exit).isZero();
        assertThat(write.out).contains("Written project into");
        assertThat(Files.readString(target.resolve("pom.xml"))).isEqualTo("<project/>");
    }

    @Test
    void refusesConflictsWithoutDecisionsAndAcceptsExplicitOnes() throws Exception {
        Path target = Files.createDirectories(workspace.resolve("project-b"));
        Files.writeString(target.resolve("pom.xml"), "user content", StandardCharsets.UTF_8);

        Result refused = run(
                "write",
                "--agent",
                agentUrl,
                "--token",
                TOKEN,
                "--zip",
                zipFile.toString(),
                "--dir",
                target.toString());
        assertThat(refused.exit).isEqualTo(1);
        assertThat(refused.err).contains("Conflicting files need a decision", "\"pom.xml\"=overwrite");
        assertThat(Files.readString(target.resolve("pom.xml"))).isEqualTo("user content");

        Result written = run(
                "write",
                "--agent",
                agentUrl,
                "--token",
                TOKEN,
                "--zip",
                zipFile.toString(),
                "--dir",
                target.toString(),
                "--decisions",
                "pom.xml=overwrite");
        assertThat(written.exit).isZero();
        assertThat(written.out).contains("backed up: pom.xml");
        assertThat(Files.readString(target.resolve("pom.xml"))).isEqualTo("<project/>");
    }

    @Test
    void rejectsPathsOutsideTheAgentWorkspaces() throws Exception {
        Path outside = Files.createDirectories(tempDir.resolve("outside"));

        Result result = run(
                "write",
                "--agent",
                agentUrl,
                "--token",
                TOKEN,
                "--zip",
                zipFile.toString(),
                "--dir",
                outside.toString());
        assertThat(result.exit).isEqualTo(1);
        assertThat(result.err).contains("FORBIDDEN");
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
