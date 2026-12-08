package dev.forgex.storage;

/** Raised when a path would escape a storage root or is not a safe storage key. */
public class UnsafeStoragePathException extends IllegalArgumentException {

    public UnsafeStoragePathException(String message) {
        super(message);
    }
}
