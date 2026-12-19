package dev.forgex.core.users;

/** Account lifecycle; disabled users cannot sign in and their sessions are ended immediately. */
public enum UserStatus {
    ACTIVE,
    DISABLED
}
