package dev.forgex.core.packages;

import java.util.Objects;

/**
 * One configured private package registry (V2.2, ADR-043): a remote ForgeX instance the
 * organization pulls provider/template packages from. Credentials authenticate against the remote
 * server's normal session login; the password never leaves the platform settings store and is
 * never returned by the API.
 */
public record PrivateRegistry(String id, String name, String baseUrl, String username, String password) {

    public PrivateRegistry {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(baseUrl, "baseUrl");
        Objects.requireNonNull(username, "username");
        Objects.requireNonNull(password, "password");
    }

    /** Administrator-authored values for create/replace; the stored record is derived. */
    public record Definition(String name, String baseUrl, String username, String password) {}
}
