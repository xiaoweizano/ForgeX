package dev.forgex.core.shared;

import java.util.List;
import java.util.Objects;

/** Generic page result. */
public record Page<T>(List<T> items, int number, int size, long totalItems, int totalPages) {

    public Page {
        items = List.copyOf(Objects.requireNonNull(items, "items"));
        if (number < 1 || size < 1) {
            throw new IllegalArgumentException("Page number and size must be positive");
        }
        if (totalItems < 0 || totalPages < 0) {
            throw new IllegalArgumentException("Page totals must not be negative");
        }
    }

    public static <T> Page<T> of(List<T> items, PageRequest request, long totalItems) {
        int totalPages = (int) ((totalItems + request.size() - 1) / request.size());
        return new Page<>(items, request.number(), request.size(), totalItems, totalPages);
    }
}
