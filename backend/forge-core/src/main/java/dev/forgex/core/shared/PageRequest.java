package dev.forgex.core.shared;

/** Validated pagination request. Page numbers are 1-based. */
public record PageRequest(int number, int size) {

    public static final int MAX_SIZE = 200;

    public PageRequest {
        if (number < 1) {
            throw new IllegalArgumentException("Page number must be at least 1");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("Page size must be between 1 and " + MAX_SIZE);
        }
    }

    public int offset() {
        return (number - 1) * size;
    }
}
