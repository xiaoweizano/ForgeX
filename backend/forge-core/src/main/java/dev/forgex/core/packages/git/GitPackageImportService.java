package dev.forgex.core.packages.git;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.ImportCommand;
import dev.forgex.core.packages.PackageImportResult;
import dev.forgex.core.packages.PackageImportService;
import dev.forgex.core.packages.PackageSourceType;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.ports.GitPackageFetcher;
import java.util.Objects;

/**
 * Git import use case (ADR-015): validates the source against {@link GitSource}, fetches the
 * pinned commit through the {@link GitPackageFetcher} port and feeds the resulting archive into
 * the regular import pipeline — so every archive, manifest and signature check applies unchanged.
 * Provenance is recorded with source type GIT, the repository URL and the pinned commit.
 */
public class GitPackageImportService {

    private final GitPackageFetcher fetcher;
    private final PackageImportService importService;
    private final GitImportSettings settings;

    public GitPackageImportService(
            GitPackageFetcher fetcher, PackageImportService importService, GitImportSettings settings) {
        this.fetcher = Objects.requireNonNull(fetcher, "fetcher");
        this.importService = Objects.requireNonNull(importService, "importService");
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    public PackageImportResult importFromGit(
            PackageType type, String repositoryUrl, String commit, String actor, String traceId) {
        return importFromGit(
                type, repositoryUrl, commit, actor, traceId, dev.forgex.core.packages.PackageVisibility.SHARED);
    }

    public PackageImportResult importFromGit(
            PackageType type,
            String repositoryUrl,
            String commit,
            String actor,
            String traceId,
            dev.forgex.core.packages.PackageVisibility visibility) {
        if (!settings.enabled()) {
            throw new ForgeXException(ApiErrorCode.FORBIDDEN, "Git package import is disabled on this instance.");
        }
        GitSource source = GitSource.parse(repositoryUrl, commit, settings.allowFileScheme());
        GitPackageFetcher.GitFetchResult fetched = fetcher.fetch(source.repositoryUrl(), source.commit());
        if (!source.commit().equals(fetched.resolvedCommit())) {
            throw new ForgeXException(
                    ApiErrorCode.GIT_SOURCE_UNAVAILABLE,
                    "The fetched HEAD (" + fetched.resolvedCommit() + ") does not match the requested commit "
                            + source.commit() + ". The repository moved during the import; retry with the new SHA.");
        }
        ImportCommand command = new ImportCommand(
                type,
                fetched.archive(),
                null,
                PackageSourceType.GIT,
                source.repositoryUrl(),
                source.commit(),
                actor,
                traceId,
                false,
                visibility);
        return importService.importPackage(command);
    }
}
