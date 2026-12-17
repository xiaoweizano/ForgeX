package dev.forgex.app.packages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.ports.GitPackageFetcher;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Git CLI fetch over a real repository built in a temp directory — offline and hermetic. Skipped
 * when no git executable is available on the test machine.
 */
class GitCliPackageFetcherTest {

    @TempDir
    Path tempDir;

    private final GitCliPackageFetcher fetcher = new GitCliPackageFetcher("git", 60, 1_000, 64L * 1024 * 1024);

    @BeforeAll
    static void requireGit() throws Exception {
        Assumptions.assumeTrue(exitCode("git", "--version") == 0, "git executable is required");
    }

    private static int exitCode(String... command) {
        try {
            Process process = new ProcessBuilder(command).start();
            process.getInputStream().readAllBytes();
            return process.waitFor(10, TimeUnit.SECONDS) ? process.exitValue() : -1;
        } catch (IOException | InterruptedException e) {
            return -1;
        }
    }

    @Test
    void fetchesDeterministicArchiveForPinnedCommit() throws Exception {
        Path repo = createProviderRepository("fetchesDeterministicArchiveForPinnedCommit");
        String commit = git(repo, "rev-parse", "HEAD").trim();
        String url = repo.toUri().toString();

        GitPackageFetcher.GitFetchResult first = fetcher.fetch(url, commit);
        GitPackageFetcher.GitFetchResult second = fetcher.fetch(url, commit);

        assertThat(first.resolvedCommit()).isEqualTo(commit);
        assertThat(second.resolvedCommit()).isEqualTo(commit);
        assertThat(first.archive()).isEqualTo(second.archive());
        assertThat(entryNames(first.archive())).contains("provider.yaml");
    }

    @Test
    void upperCaseCommitIsAcceptedAndNormalized() throws Exception {
        Path repo = createProviderRepository("upperCaseCommitIsAcceptedAndNormalized");
        String commit = git(repo, "rev-parse", "HEAD").trim();

        GitPackageFetcher.GitFetchResult result = fetcher.fetch(repo.toUri().toString(), commit.toUpperCase());

        assertThat(result.resolvedCommit()).isEqualTo(commit);
    }

    @Test
    void unknownCommitIsUnavailable() throws Exception {
        Path repo = createProviderRepository("unknownCommitIsUnavailable");
        String missing = "ffffffffffffffffffffffffffffffffffffffff";

        assertThatThrownBy(() -> fetcher.fetch(repo.toUri().toString(), missing))
                .isInstanceOfSatisfying(
                        ForgeXException.class,
                        e -> assertThat(e.code()).isEqualTo(ApiErrorCode.GIT_SOURCE_UNAVAILABLE));
    }

    @Test
    void nonRepositoryTargetIsUnavailable() {
        Path empty = tempDir.resolve("not-a-repo");

        assertThatThrownBy(() -> fetcher.fetch(empty.toUri().toString(), "f".repeat(40)))
                .isInstanceOfSatisfying(
                        ForgeXException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.GIT_SOURCE_UNAVAILABLE))
                .hasMessageContaining("clone");
    }

    /** Copies the shipped sa-token example provider into a fresh git repository and commits it. */
    private Path createProviderRepository(String name) throws Exception {
        Path root = Paths.get(System.getProperty("forgex.repo.root", "../.."))
                .toAbsolutePath()
                .normalize();
        Path example = Paths.get(root.toString(), "examples", "packages", "providers", "sa-token");
        Path repo = tempDir.resolve(name);
        try (var walk = Files.walk(example)) {
            for (Path source : walk.filter(Files::isRegularFile).toList()) {
                Path target = repo.resolve(example.relativize(source).toString());
                Files.createDirectories(target.getParent());
                Files.copy(source, target);
            }
        }
        git(repo, "init");
        git(repo, "add", "-A");
        git(repo, "-c", "user.name=forge-test", "-c", "user.email=forge-test@example.com", "commit", "-m", "fixture");
        return repo;
    }

    private static String git(Path directory, String... args) throws Exception {
        List<String> command = new ArrayList<>();
        command.add("git");
        command.addAll(List.of(args));
        Process process = new ProcessBuilder(command)
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .start();
        String output;
        try (InputStream stream = process.getInputStream()) {
            output = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        boolean finished = process.waitFor(30, TimeUnit.SECONDS);
        assertThat(finished).as("git " + String.join(" ", args)).isTrue();
        assertThat(process.exitValue())
                .as("git " + String.join(" ", args) + ": " + output)
                .isZero();
        return output;
    }

    private static List<String> entryNames(byte[] archive) throws IOException {
        List<String> names = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    names.add(entry.getName());
                }
            }
        }
        return names;
    }
}
