package dev.forgex.app.build;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.build.BuildVerificationOutcome;
import dev.forgex.core.build.BuildVerificationPolicy;
import dev.forgex.core.build.BuildVerificationStatus;
import dev.forgex.core.build.ports.BuildVerifier;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Local-mode build verification: extracts the artifact into a fresh temp workspace, runs the
 * configured build command with a scrubbed environment, a strict timeout, capped output capture,
 * process-tree termination and unconditional workspace cleanup.
 *
 * <p>Server mode must not use this verifier (ADR-016); the policy gate rejects it upstream.
 */
public class LocalProcessBuildVerifier implements BuildVerifier {

    private static final Logger log = LoggerFactory.getLogger(LocalProcessBuildVerifier.class);

    /** Environment variables forwarded to Maven; everything else (tokens, credentials) is dropped. */
    private static final List<String> FORWARDED_ENV = List.of(
            "JAVA_HOME",
            "MAVEN_OPTS",
            "HTTP_PROXY",
            "HTTPS_PROXY",
            "NO_PROXY",
            "http_proxy",
            "https_proxy",
            "no_proxy",
            "M2_HOME",
            "USERPROFILE",
            "HOME",
            "TEMP",
            "TMP",
            "SystemRoot",
            "PATH",
            "Path",
            "PATHEXT",
            "ComSpec");

    private static List<String> effectiveCommand(BuildVerificationPolicy policy) {
        List<String> configured = policy.command();
        List<String> command = new ArrayList<>(configured);
        // Resolve the Maven executable: an explicitly configured path wins, then the generated
        // project's wrapper, then MAVEN_HOME/bin, then PATH.
        if (!configured.isEmpty() && ("mvn".equals(configured.get(0)) || "mvnw".equals(configured.get(0)))) {
            command.set(0, resolveMaven(configured.get(0)));
        }
        if (policy.mavenSettingsFile() != null && !policy.mavenSettingsFile().isBlank()) {
            command.add("-s");
            command.add(policy.mavenSettingsFile());
        }
        return command;
    }

    static String resolveMaven(String requested) {
        String configuredPath = System.getProperty("forgex.build.verification.maven");
        if (configuredPath != null && !configuredPath.isBlank() && Files.isRegularFile(Paths.get(configuredPath))) {
            return configuredPath;
        }
        if ("mvnw".equals(requested)) {
            return requested; // resolved inside the generated project directory
        }
        String mavenHome = System.getenv("MAVEN_HOME");
        String m2Home = System.getenv("M2_HOME");
        boolean windows = System.getProperty("os.name", "")
                .toLowerCase(java.util.Locale.ROOT)
                .contains("win");
        String executable = windows ? "mvn.cmd" : "mvn";
        for (String home : new String[] {mavenHome, m2Home}) {
            if (home != null && !home.isBlank()) {
                Path candidate = Paths.get(home, "bin", executable);
                if (Files.isRegularFile(candidate)) {
                    return candidate.toAbsolutePath().toString();
                }
            }
        }
        return requested; // fall back to PATH resolution
    }

    @Override
    public BuildVerificationOutcome verify(byte[] artifactZip, BuildVerificationPolicy policy) {
        Path workspace;
        try {
            workspace = Files.createTempDirectory("forgex-build-");
        } catch (IOException e) {
            throw new ForgeXException(
                    ApiErrorCode.BUILD_VERIFICATION_UNAVAILABLE, "Could not create a build workspace.", e);
        }
        Instant startedAt = Instant.now();
        try {
            extract(artifactZip, workspace);
            ProcessBuilder builder = new ProcessBuilder(effectiveCommand(policy)).directory(workspace.toFile());
            scrubEnvironment(builder.environment());
            if (policy.offline()) {
                builder.environment().put("MAVEN_ARGS", "-o");
            }
            Process process = builder.start();
            process.getOutputStream().close();

            DrainOutput stdout = new DrainOutput(process.getInputStream(), policy.maxLogBytes());
            DrainOutput stderr = new DrainOutput(process.getErrorStream(), policy.maxLogBytes());
            Thread stdoutThread = new Thread(stdout, "forgex-build-stdout");
            Thread stderrThread = new Thread(stderr, "forgex-build-stderr");
            stdoutThread.start();
            stderrThread.start();

            boolean finished = process.waitFor(policy.timeoutSeconds(), TimeUnit.SECONDS);
            if (!finished) {
                terminateTree(process);
                stdoutThread.join(2_000);
                stderrThread.join(2_000);
                return outcome(
                        BuildVerificationStatus.TIMED_OUT,
                        -1,
                        startedAt,
                        stdout.text() + stderr.text() + "\n[build verification timed out]",
                        policy);
            }
            stdoutThread.join(5_000);
            stderrThread.join(5_000);
            return outcome(
                    process.exitValue() == 0 ? BuildVerificationStatus.PASSED : BuildVerificationStatus.FAILED,
                    process.exitValue(),
                    startedAt,
                    stdout.text() + stderr.text(),
                    policy);
        } catch (IOException e) {
            return outcome(
                    BuildVerificationStatus.FAILED,
                    -1,
                    startedAt,
                    "Build process could not start: " + e.getMessage(),
                    policy);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return outcome(
                    BuildVerificationStatus.CANCELLED, -1, startedAt, "[build verification interrupted]", policy);
        } finally {
            deleteWorkspace(workspace);
        }
    }

    private static BuildVerificationOutcome outcome(
            BuildVerificationStatus status,
            int exitCode,
            Instant startedAt,
            String logText,
            BuildVerificationPolicy policy) {
        long durationMs = Duration.between(startedAt, Instant.now()).toMillis();
        return new BuildVerificationOutcome(status, exitCode, durationMs, logText, policy.command());
    }

    private static void extract(byte[] zip, Path workspace) throws IOException {
        Path root = workspace.toRealPath();
        int entries = 0;
        try (ZipInputStream stream = new ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = stream.getNextEntry()) != null) {
                if (++entries > 20_000) {
                    throw new IOException("artifact contains too many entries");
                }
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName();
                if (name.startsWith("/") || name.contains("\\") || name.contains("..")) {
                    throw new IOException("unsafe artifact path");
                }
                Path target = root.resolve(name).normalize();
                if (!target.startsWith(root)) {
                    throw new IOException("artifact entry escapes the workspace");
                }
                Files.createDirectories(target.getParent());
                Files.copy(stream, target);
            }
        }
    }

    private static void scrubEnvironment(Map<String, String> target) {
        Map<String, String> inherited = new LinkedHashMap<>(System.getenv());
        target.clear();
        for (String name : FORWARDED_ENV) {
            String value = inherited.get(name);
            if (value != null) {
                target.put(name, value);
            }
        }
        if (!target.containsKey("PATH") && !target.containsKey("Path")) {
            target.put("PATH", inherited.getOrDefault("PATH", ""));
        }
    }

    private static void terminateTree(Process process) {
        List<ProcessHandle> descendants = new ArrayList<>();
        process.descendants().forEach(descendants::add);
        descendants.sort(Comparator.comparingLong(ProcessHandle::pid).reversed());
        for (ProcessHandle handle : descendants) {
            handle.destroyForcibly();
        }
        process.destroyForcibly();
    }

    private static void deleteWorkspace(Path workspace) {
        try (Stream<Path> paths = Files.walk(workspace)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    log.warn("Could not delete build workspace entry", e);
                }
            });
        } catch (IOException e) {
            log.warn("Could not clean the build workspace", e);
        }
    }

    /** Drains a stream up to a byte cap, then keeps draining without buffering. */
    private static final class DrainOutput implements Runnable {
        private final InputStream stream;
        private final int maxBytes;
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        private DrainOutput(InputStream stream, int maxBytes) {
            this.stream = stream;
            this.maxBytes = maxBytes;
        }

        @Override
        public void run() {
            byte[] chunk = new byte[8_192];
            try {
                int read;
                while ((read = stream.read(chunk)) != -1) {
                    int remaining = maxBytes - buffer.size();
                    if (remaining > 0) {
                        buffer.write(chunk, 0, Math.min(remaining, read));
                    }
                }
            } catch (IOException e) {
                // The process may be killed mid-read; the partial buffer is still useful.
            }
        }

        private String text() {
            String text = buffer.toString(StandardCharsets.UTF_8);
            return (buffer.size() >= maxBytes ? text + "\n[output truncated]" : text).replace("\r\n", "\n");
        }
    }
}
