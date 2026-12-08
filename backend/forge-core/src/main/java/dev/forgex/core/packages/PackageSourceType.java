package dev.forgex.core.packages;

/** Where an installed package came from. GIT is reserved for V1.1 (ADR-015). */
public enum PackageSourceType {
    UPLOAD,
    GIT,
    BUILTIN
}
