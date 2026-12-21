package dev.forgex.core.packages;

/** Where an installed package came from. OFFLINE_CATALOG is an air-gapped bundle (V2.1). */
public enum PackageSourceType {
    UPLOAD,
    GIT,
    BUILTIN,
    OFFLINE_CATALOG,
    /** Pulled from a configured private package registry (V2.2). */
    REGISTRY
}
