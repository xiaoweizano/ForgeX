package dev.forgex.core.packages.git;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.PackageImportService;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.ports.GitPackageFetcher;
import dev.forgex.core.packages.ports.PackageBlobStore;
import dev.forgex.core.validator.ArchiveInspector;
import dev.forgex.core.validator.ManifestValidator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;

/**
 * Use-case rules for Git import. Only the paths up to the fetch and the resolved-commit check run
 * here — the delegation into the regular import pipeline (including provenance) is covered by the
 * forge-app integration tests, so the unused import-pipeline ports are left null on purpose.
 */
class GitPackageImportServiceTest {

    private static final String SHA = "1234567890abcdef1234567890abcdef12345678";
    private static final String URL = "https://example.com/org/repo.git";

    @Test
    void rejectsDisabledFeature() {
        GitPackageImportService disabled = new GitPackageImportService(
                (url, commit) -> {
                    throw new AssertionError("fetcher must not run for a disabled feature");
                },
                importService(),
                new GitImportSettings(false, true));
        assertThatThrownBy(() -> disabled.importFromGit(PackageType.PROVIDER, URL, SHA, "op", null))
                .isInstanceOfSatisfying(
                        ForgeXException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.FORBIDDEN))
                .hasMessageContaining("disabled");
    }

    @Test
    void rejectsFileSchemeOutsideLocalMode() {
        GitPackageImportService service = service(true, false, (url, commit) -> {
            throw new AssertionError("fetcher must not run for an invalid source");
        });
        assertThatThrownBy(() -> service.importFromGit(PackageType.PROVIDER, "file:///repos/pkg", SHA, "op", null))
                .isInstanceOfSatisfying(
                        ForgeXException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.VALIDATION_FAILED))
                .hasMessageContaining("local runtime mode");
    }

    @Test
    void rejectsInvalidSourceBeforeFetching() {
        GitPackageImportService service = service(true, true, (url, commit) -> {
            throw new AssertionError("fetcher must not run for an invalid source");
        });
        assertThatThrownBy(() -> service.importFromGit(PackageType.PROVIDER, URL, "main", "op", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("full 40- or 64-character");
        assertThatThrownBy(
                        () -> service.importFromGit(PackageType.TEMPLATE, "http://example.com/r.git", SHA, "op", null))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("https://");
    }

    @Test
    void rejectsFetchedHeadMismatch() {
        GitPackageImportService service = service(
                true,
                true,
                (url, commit) ->
                        new GitPackageFetcher.GitFetchResult(new byte[0], "ffffffffffffffffffffffffffffffffffffffff"));
        assertThatThrownBy(() -> service.importFromGit(PackageType.PROVIDER, URL, SHA, "op", null))
                .isInstanceOfSatisfying(
                        ForgeXException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.GIT_SOURCE_UNAVAILABLE))
                .hasMessageContaining("does not match the requested commit");
    }

    @Test
    void normalizesSourceBeforeFetching() {
        AtomicReference<String> fetchedUrl = new AtomicReference<>();
        AtomicReference<String> fetchedCommit = new AtomicReference<>();
        GitPackageImportService service = service(true, true, (url, commit) -> {
            fetchedUrl.set(url);
            fetchedCommit.set(commit);
            return new GitPackageFetcher.GitFetchResult(new byte[0], commit);
        });
        assertThatThrownBy(() ->
                        service.importFromGit(PackageType.PROVIDER, "  " + URL + "  ", SHA.toUpperCase(), "op", null))
                // The empty archive fails the regular import, proving the fetch ran on the
                // normalized source and the resolved-commit check passed.
                .isInstanceOf(dev.forgex.core.packages.PackageInvalidException.class);
        assertThat(fetchedUrl.get()).isEqualTo(URL);
        assertThat(fetchedCommit.get()).isEqualTo(SHA);
    }

    private static PackageImportService importService() {
        return new PackageImportService(
                new ArchiveInspector(),
                new ManifestValidator(),
                null,
                new PackageBlobStore() {
                    @Override
                    public String store(PackageType type, byte[] content) {
                        return "storage-key";
                    }

                    @Override
                    public byte[] read(PackageType type, String storageKey) {
                        throw new UnsupportedOperationException("not used in this test");
                    }
                },
                new dev.forgex.core.packages.ports.PackageInstallationPort() {
                    @Override
                    public void install(
                            dev.forgex.core.packages.ProviderInstallation installation,
                            java.util.List<dev.forgex.core.validator.PackageFileEntry> files,
                            dev.forgex.core.packages.PackageSourceRow source,
                            dev.forgex.core.audit.AuditEvent audit) {
                        // not reached in this test
                    }

                    @Override
                    public void install(
                            dev.forgex.core.packages.TemplateInstallation installation,
                            java.util.List<dev.forgex.core.validator.PackageFileEntry> files,
                            dev.forgex.core.packages.PackageSourceRow source,
                            dev.forgex.core.audit.AuditEvent audit) {
                        // not reached in this test
                    }
                },
                null,
                null,
                new dev.forgex.core.audit.AuditEventRepository() {
                    @Override
                    public void append(dev.forgex.core.audit.AuditEvent event) {}

                    @Override
                    public dev.forgex.core.shared.Page<dev.forgex.core.audit.AuditEvent> list(
                            dev.forgex.core.shared.PageRequest request, String q, String eventType, String actor) {
                        throw new UnsupportedOperationException();
                    }

                    @Override
                    public int deleteOlderThan(java.time.Instant cutoff) {
                        throw new UnsupportedOperationException();
                    }
                },
                () -> "test-instance-id",
                Clock.fixed(Instant.parse("2026-12-17T00:00:00Z"), ZoneOffset.UTC));
    }

    private static GitPackageImportService service(
            boolean enabled,
            boolean allowFileScheme,
            BiFunction<String, String, GitPackageFetcher.GitFetchResult> fetcher) {
        return new GitPackageImportService(
                fetcher::apply, importService(), new GitImportSettings(enabled, allowFileScheme));
    }
}
