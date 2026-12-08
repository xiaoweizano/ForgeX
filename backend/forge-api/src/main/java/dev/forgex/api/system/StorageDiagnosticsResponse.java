package dev.forgex.api.system;

import java.util.List;
import java.util.Objects;

/** Storage diagnostics without filesystem paths. */
public record StorageDiagnosticsResponse(
        boolean available,
        boolean writable,
        long totalBytes,
        long usableBytes,
        List<StorageAreaResponse> areas,
        List<String> messages) {

    public StorageDiagnosticsResponse {
        areas = List.copyOf(Objects.requireNonNull(areas, "areas"));
        messages = List.copyOf(Objects.requireNonNull(messages, "messages"));
    }

    public record StorageAreaResponse(String name, long fileCount, long sizeBytes) {

        public StorageAreaResponse {
            Objects.requireNonNull(name, "name");
        }
    }
}
