package dev.forgex.repository.migration;

/** Raised when migrations cannot be loaded, validated or applied. Messages are safe for logs. */
public class MigrationException extends RuntimeException {

    public MigrationException(String message) {
        super(message);
    }

    public MigrationException(String message, Throwable cause) {
        super(message, cause);
    }
}
