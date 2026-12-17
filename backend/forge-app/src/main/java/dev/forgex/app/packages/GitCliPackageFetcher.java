package dev.forgex.app.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.DeterministicZip;
import dev.forgex.core.packages.ports.GitPackageFetcher;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Git package fetch over a constrained {@code git} subprocess (ADR-015): full clone with
 * {@code --no-checkout}, a detached checkout of the pinned commit, a resolved-SHA verification,
 * a scrubbed environment that can never prompt for credentials, strict per-command timeouts,
 * capped output capture, working-tree size limits, process-tree termination and unconditional
 * workspace cleanup. Nothing from the repository is executed; the checkout is only read as data
 * and packed into a deterministic ZIP that enters the regular untrusted import pipeline.
 */
public class GitCliPackageFetcher implements GitPackageFetcher {

    private static final Logger log = LoggerFactory.getLogger(GitCliPackageFetcher.class);

    /** Environment variables forwarded to git; everything else (tokens, credentials) is dropped. */
    private static final List<String> FORWARDED_ENV = List.of(
            "HTTP_PROXY",
            "HTTPS_PROXY",
            "NO_PROXY",
            "http_proxy",
            "https_proxy",
            "no_proxy",
            "HOME",
            "USERPROFILE",
            "SystemRoot",
            "TEMP",
            "TMP",
            "PATH",
            "Path",
            "PATHEXT",
            "ComSpec");

    private static final int MAX_OUTPUT_BYTES = 64 * 1024;
    private static final int ERROR_TAIL_CHARS = 2_000;

    private final String executable;
    private final int timeoutSeconds;
    private final int maxFiles;
    private final long maxTotalBytes;

    public GitCliPackageFetcher(String executable, int timeoutSeconds, int maxFiles, long maxTotalBytes) {
        this.executable = executable;
        this.timeoutSeconds = timeoutSeconds;
        this.maxFiles = maxFiles;
        this.maxTotalBytes = maxTotalBytes;
    }

    @Override
    public GitFetchResult fetch(String repositoryUrl, String commit) {
        Path workspace;
        try {
            workspace = Files.createTempDirectory("forgex-git-");
        } catch (IOException e) {
            throw unavailable("Could not create a Git workspace.", e);
        }
        try {
            run("clone", List.of(executable, "clone", "--no-checkout", "--", repositoryUrl, "."), workspace);
            run(
                    "checkout",
                    List.of(executable, "-c", "advice.detachedHead=false", "checkout", "--detach", commit),
                    workspace);
            String head = run("rev-parse", List.of(executable, "rev-parse", "HEAD"), workspace)
                    .trim()
                    .toLowerCase(java.util.Locale.ROOT);
            if (!commit.equalsIgnoreCase(head)) {
                throw unavailable("The fetched HEAD (" + head + ") does not match the requested commit.", null);
            }
            return new GitFetchResult(packCheckout(workspace), head);
        } finally {
            deleteWorkspace(workspace);
        }
    }

    /** Runs one git command; any start failure, nonzero exit or timeout maps to GIT_SOURCE_UNAVAILABLE. */
    private String run(String operation, List<String> command, Path directory) {
        ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile());
        // Merge stderr into stdout so git's diagnostic output (fatal: ...) lands in the error tail.
        builder.redirectErrorStream(true);
        scrubEnvironment(builder.environment());
        Process process;
        try {
            process = builder.start();
        } catch (IOException e) {
            throw unavailable(
                    "The git executable '" + executable + "' could not be started. Install git or configure"
                            + " forgex.git.executable.",
                    e);
        }
        try {
            process.getOutputStream().close();
        } catch (IOException e) {
            // stdin close is best-effort; the drain thread and timeout still bound the command.
        }
        DrainOutput output = new DrainOutput(process.getInputStream());
        Thread drainThread = new Thread(output, "forgex-git-output");
        drainThread.start();
        boolean finished;
        try {
            finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            terminateTree(process);
            throw unavailable("The git command was interrupted.", e);
        }
        if (!finished) {
            terminateTree(process);
            throw unavailable("The git command timed out after " + timeoutSeconds + "s.", null);
        }
        try {
            drainThread.join(5_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (process.exitValue() != 0) {
            throw unavailable(
                    "git " + operation + " failed (exit " + process.exitValue() + "): " + output.tail(), null);
        }
        return output.text();
    }

    /** Packs the checked-out working tree (excluding .git and non-regular files) into a deterministic ZIP. */
    private byte[] packCheckout(Path workspace) {
        TreeMap<String, byte[]> files = new TreeMap<>();
        long[] totalBytes = {0};
        try (Stream<Path> paths = Files.walk(workspace)) {
            paths.filter(path -> !isInsideDotGit(workspace, path)).forEach(path -> {
                BasicFileAttributes attributes;
                try {
                    attributes = Files.readAttributes(path, BasicFileAttributes.class);
                } catch (IOException e) {
                    throw unavailable("Could not read the checkout entry " + path.getFileName() + ".", e);
                }
                // Symlinks and other special files cannot be represented as regular ZIP entries; the
                // manifest validation then rejects any archive that misses a declared file.
                if (!attributes.isRegularFile()) {
                    return;
                }
                int fileCount = files.size() + 1;
                if (fileCount > maxFiles) {
                    throw unavailable("The repository checkout exceeds the " + maxFiles + " file limit.", null);
                }
                long size = attributes.size();
                if (totalBytes[0] + size > maxTotalBytes) {
                    throw unavailable("The repository checkout exceeds the total size limit.", null);
                }
                String relative = workspace.relativize(path).toString().replace('\\', '/');
                try {
                    byte[] content = Files.readAllBytes(path);
                    files.put(relative, content);
                    totalBytes[0] += content.length;
                } catch (IOException e) {
                    throw unavailable("Could not read the checkout file " + relative + ".", e);
                }
            });
        } catch (IOException e) {
            throw unavailable("Could not walk the repository checkout.", e);
        }
        if (files.isEmpty()) {
            throw unavailable("The pinned commit has an empty working tree.", null);
        }
        return DeterministicZip.build(files);
    }

    private static boolean isInsideDotGit(Path workspace, Path path) {
        for (Path part : workspace.relativize(path)) {
            if (".git".equals(part.toString())) {
                return true;
            }
        }
        return false;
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
        // Never allow git to prompt for credentials or read the system-wide config; a prompt would
        // hang the import until the timeout, and system config could rewrite the repository URL.
        target.put("GIT_TERMINAL_PROMPT", "0");
        target.put("GIT_CONFIG_NOSYSTEM", "1");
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
                    log.warn("Could not delete Git workspace entry", e);
                }
            });
        } catch (IOException e) {
            log.warn("Could not clean the Git workspace", e);
        }
    }

    private static ForgeXException unavailable(String message, Throwable cause) {
        return cause == null
                ? new ForgeXException(ApiErrorCode.GIT_SOURCE_UNAVAILABLE, message)
                : new ForgeXException(ApiErrorCode.GIT_SOURCE_UNAVAILABLE, message, cause);
    }

    /** Drains a process stream up to a byte cap, then keeps draining without buffering. */
    private static final class DrainOutput implements Runnable {
        private final InputStream stream;
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        private DrainOutput(InputStream stream) {
            this.stream = stream;
        }

        @Override
        public void run() {
            byte[] chunk = new byte[8_192];
            try {
                int read;
                while ((read = stream.read(chunk)) != -1) {
                    int remaining = MAX_OUTPUT_BYTES - buffer.size();
                    if (remaining > 0) {
                        buffer.write(chunk, 0, Math.min(remaining, read));
                    }
                }
            } catch (IOException e) {
                // The process may be killed mid-read; the partial buffer is still useful.
            }
        }

        private String text() {
            return buffer.toString(StandardCharsets.UTF_8).replace("\r\n", "\n").trim();
        }

        private String tail() {
            String text = text();
            return text.length() <= ERROR_TAIL_CHARS ? text : "…" + text.substring(text.length() - ERROR_TAIL_CHARS);
        }
    }
}
