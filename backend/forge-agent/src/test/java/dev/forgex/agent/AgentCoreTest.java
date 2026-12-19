package dev.forgex.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.generation.ArchiveWriter;
import dev.forgex.core.packages.DeterministicZip;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Agent safety rules without sockets: token check, fail-closed workspaces and delegation. */
class AgentCoreTest {

    @TempDir
    Path tempDir;

    private static final byte[] ZIP =
            DeterministicZip.build(Map.of("pom.xml", "<project/>".getBytes(StandardCharsets.UTF_8)));

    private AgentCore core(List<String> workspaces) {
        return new AgentCore(workspaces, "test-token", Clock.systemUTC());
    }

    @Test
    void checksTheBearerTokenConstantTime() {
        AgentCore core = core(List.of());
        assertThat(core.authorized("Bearer test-token")).isTrue();
        assertThat(core.authorized("Bearer wrong")).isFalse();
        assertThat(core.authorized("test-token")).isFalse();
        assertThat(core.authorized(null)).isFalse();
    }

    @Test
    void failsClosedWithoutApprovedWorkspaces() throws Exception {
        AgentCore core = core(List.of());
        Path target = Files.createDirectory(tempDir.resolve("target"));

        assertThatThrownBy(() -> core.write(target.toString(), ZIP, Map.of(), "req-1"))
                .isInstanceOfSatisfying(
                        ForgeXException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.FORBIDDEN))
                .hasMessageContaining("no approved workspaces");
    }

    @Test
    void writesInsideAnApprovedWorkspaceOnly() throws Exception {
        Path workspace = Files.createDirectory(tempDir.resolve("workspace"));
        Path inside = Files.createDirectories(workspace.resolve("project"));
        Path outside = Files.createDirectory(tempDir.resolve("outside"));
        AgentCore core = core(List.of(workspace.toString()));

        ArchiveWriter.WritePreview preview = core.preview(inside.toString(), ZIP);
        assertThat(preview.files()).hasSize(1);
        assertThat(preview.files().get(0).state()).isEqualTo("NEW");
        assertThat(Files.exists(inside.resolve("pom.xml"))).isFalse();

        ArchiveWriter.WriteOutcome outcome = core.write(inside.toString(), ZIP, Map.of(), "req-1");
        assertThat(outcome.written()).containsExactly("pom.xml");
        assertThat(Files.exists(inside.resolve("pom.xml"))).isTrue();

        assertThatThrownBy(() -> core.write(outside.toString(), ZIP, Map.of(), "req-2"))
                .isInstanceOfSatisfying(
                        ForgeXException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.FORBIDDEN))
                .hasMessageContaining("outside the agent's approved workspaces");
    }

    @Test
    void keepsTheConflictDecisionContract() throws Exception {
        Path workspace = Files.createDirectory(tempDir.resolve("ws2"));
        AgentCore core = core(List.of(workspace.toString()));
        Files.writeString(workspace.resolve("pom.xml"), "user content", StandardCharsets.UTF_8);

        assertThatThrownBy(() -> core.write(workspace.toString(), ZIP, Map.of(), "req-3"))
                .isInstanceOfSatisfying(
                        ForgeXException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.CONFLICT));

        ArchiveWriter.WriteOutcome outcome =
                core.write(workspace.toString(), ZIP, Map.of("pom.xml", "overwrite"), "req-4");
        assertThat(outcome.backedUp()).containsExactly("pom.xml");
        assertThat(Files.readString(workspace.resolve("pom.xml"))).isEqualTo("<project/>");
    }

    @Test
    void opensOnlyApprovedPathsThroughTheConfiguredCommand() throws Exception {
        Path workspace = Files.createDirectory(tempDir.resolve("ws3"));
        Path outside = Files.createDirectory(tempDir.resolve("outside3"));
        List<List<String>> launched = new java.util.ArrayList<>();
        AgentCore core = new AgentCore(List.of(workspace.toString()), "test-token", Clock.systemUTC(), launched::add);

        Map<String, Object> result = core.open(workspace.toString(), List.of("code"));
        assertThat(launched).hasSize(1);
        assertThat(launched.get(0))
                .containsExactly("code", workspace.toRealPath().toString());
        assertThat(result.get("opened")).isEqualTo(workspace.toRealPath().toString());

        assertThatThrownBy(() -> core.open(outside.toString(), List.of("code")))
                .isInstanceOfSatisfying(
                        ForgeXException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.FORBIDDEN));
        assertThat(launched).hasSize(1);
    }
}
