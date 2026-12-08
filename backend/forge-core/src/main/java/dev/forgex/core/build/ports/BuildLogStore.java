package dev.forgex.core.build.ports;

/**
 * Stores build logs. Keys are platform-generated under the logs area; callers never supply
 * filesystem paths. Sanitization happens before storage.
 */
public interface BuildLogStore {

    String store(String jobId, String log);

    String read(String storageKey);
}
