package dev.forgex.storage;

/** Raised when the configured storage root cannot be used. */
public class StorageInitializationException extends RuntimeException {

    public StorageInitializationException(String message) {
        super(message);
    }

    public StorageInitializationException(String message, Throwable cause) {
        super(message, cause);
    }
}
