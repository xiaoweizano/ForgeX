package dev.forgex.core.packages.ports;

/** Fetches a package source from a Git repository pinned to an immutable commit (ADR-015). */
public interface GitPackageFetcher {

    /**
     * Clones {@code repositoryUrl}, checks out {@code commit} and returns the checkout as a
     * deterministic ZIP archive together with the resolved commit SHA. The archive content follows
     * the exact same untrusted-input pipeline as an uploaded package.
     */
    GitFetchResult fetch(String repositoryUrl, String commit);

    /** The checked-out working tree as a deterministic ZIP plus the resolved full commit SHA. */
    record GitFetchResult(byte[] archive, String resolvedCommit) {}
}
