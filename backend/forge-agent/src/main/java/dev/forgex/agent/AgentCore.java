package dev.forgex.agent;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.generation.ArchiveWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Transport-free core of the local agent (V1.3): token authentication, the approved-workspace
 * boundary and the delegated {@link ArchiveWriter} operations. The HTTP shell only parses requests
 * and serializes results, so every safety rule is testable without sockets.
 *
 * <p>Fail-closed: with no approved workspaces every write is rejected; a target must resolve
 * (symlinks included) inside one of the approved workspaces.
 */
public final class AgentCore {

    private final ArchiveWriter writer;
    private final List<Path> workspaces;
    private final byte[] token;
    private final java.util.function.Consumer<List<String>> launcher;

    public AgentCore(Collection<String> workspaceDirectories, String token, Clock clock) {
        this(workspaceDirectories, token, clock, command -> {});
    }

    public AgentCore(
            Collection<String> workspaceDirectories,
            String token,
            Clock clock,
            java.util.function.Consumer<List<String>> launcher) {
        this.writer = new ArchiveWriter(clock);
        this.token = Objects.requireNonNull(token, "token").getBytes(StandardCharsets.UTF_8);
        this.launcher = Objects.requireNonNull(launcher, "launcher");
        if (token.isBlank()) {
            throw new IllegalArgumentException("The agent token must not be blank.");
        }
        List<Path> approved = new ArrayList<>();
        for (String directory : workspaceDirectories) {
            Path path = ArchiveWriter.validatedDirectory(directory);
            try {
                approved.add(path.toRealPath());
            } catch (java.io.IOException e) {
                throw new IllegalArgumentException("Workspace is not readable: " + directory, e);
            }
        }
        this.workspaces = List.copyOf(approved);
    }

    /** Constant-time bearer-token check. */
    public boolean authorized(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            return false;
        }
        byte[] presented = authorizationHeader.substring("Bearer ".length()).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(token, presented);
    }

    public List<String> workspaces() {
        return workspaces.stream().map(Path::toString).toList();
    }

    public ArchiveWriter.WritePreview preview(String directory, byte[] zip) {
        requireApprovedWorkspace(directory);
        return writer.preview(zip, directory);
    }

    public ArchiveWriter.WriteOutcome write(
            String directory, byte[] zip, Map<String, String> decisions, String requestId) {
        requireApprovedWorkspace(directory);
        return writer.write(zip, directory, decisions, requestId);
    }

    /**
     * Opens a path in the configured IDE (or the system file manager) after the workspace check.
     * The command is handed to the injected launcher so the boundary logic stays testable.
     */
    public Map<String, Object> open(String path, List<String> openCommand) {
        requireApprovedWorkspace(path);
        Path target = Path.of(path.strip()).normalize();
        List<String> command = new ArrayList<>();
        if (openCommand == null || openCommand.isEmpty()) {
            boolean windows = System.getProperty("os.name", "")
                    .toLowerCase(java.util.Locale.ROOT)
                    .contains("win");
            command.add(windows ? "explorer" : "xdg-open");
        } else {
            command.addAll(openCommand);
        }
        command.add(target.toString());
        launcher.accept(command);
        return Map.of("opened", target.toString(), "command", command.get(0));
    }

    /** The target must be an existing directory whose real path lies inside an approved workspace. */
    void requireApprovedWorkspace(String directory) {
        if (workspaces.isEmpty()) {
            throw new ForgeXException(
                    ApiErrorCode.FORBIDDEN, "The agent has no approved workspaces; start it with --allow <directory>.");
        }
        Path target = ArchiveWriter.validatedDirectory(directory);
        Path real;
        try {
            real = target.toRealPath();
        } catch (java.io.IOException e) {
            throw new ForgeXException(ApiErrorCode.VALIDATION_FAILED, "The target directory could not be resolved.", e);
        }
        for (Path workspace : workspaces) {
            if (real.startsWith(workspace)) {
                return;
            }
        }
        throw new ForgeXException(ApiErrorCode.FORBIDDEN, "The directory is outside the agent's approved workspaces.");
    }
}
