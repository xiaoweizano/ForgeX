package dev.forgex.core.generation.ports;

/** Storage port for generated ZIP and report blobs under the artifacts area. */
public interface GeneratedArtifactStore {

    /** Stores content and returns the platform-generated key, e.g. {@code artifacts/<ulid>.zip}. */
    String store(byte[] content, String fileNameExtension);

    byte[] read(String storageKey);

    /** Deletes the blob for a platform-generated key; missing files are ignored. */
    void delete(String storageKey);
}
