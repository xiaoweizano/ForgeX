package dev.forgex.core.platform.ports;

import java.util.Map;

/** Persistence port for non-secret platform settings (V2.0 organization overrides). */
public interface PlatformSettingRepository {

    /** All stored key/value pairs. */
    Map<String, String> findAll();

    /** Creates or replaces one setting. */
    void put(String key, String value);

    /** Removes one setting; absent keys are ignored. */
    void delete(String key);
}
