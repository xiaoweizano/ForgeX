package dev.forgex.core.packages;

/**
 * Catalog visibility of an installed package version (V2.0). {@link #SHARED} versions belong to the
 * organization catalog and are visible to every team member; {@link #PRIVATE} versions are a
 * submission's private draft — only the account that imported them (and administrators) see them
 * until an administrator approves the version, which publishes it to the shared catalog.
 */
public enum PackageVisibility {
    SHARED,
    PRIVATE
}
