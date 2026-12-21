package dev.forgex.core.packages;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Organization package signing policy (V2.1): whether imports must carry a valid signature and an
 * optional allowlist of accepted publishers. Stored as platform settings
 * ({@code signing.required}, {@code signing.allowed-publishers}); built-in official packages are
 * always exempt from the requirement. An empty publisher allowlist accepts every publisher whose
 * key is registered.
 */
public record SigningPolicy(boolean required, List<String> allowedPublishers) {

    public static final String REQUIRED_KEY = "signing.required";
    public static final String PUBLISHERS_KEY = "signing.allowed-publishers";

    public SigningPolicy {
        allowedPublishers = List.copyOf(allowedPublishers == null ? List.of() : allowedPublishers);
    }

    /** Default policy: signatures are optional, every registered publisher is accepted. */
    public static SigningPolicy disabled() {
        return new SigningPolicy(false, List.of());
    }

    /** Parses the policy settings; malformed or blank entries are skipped. */
    public static SigningPolicy parse(Map<String, String> settings) {
        if (settings == null) {
            return disabled();
        }
        boolean required = settings.get(REQUIRED_KEY) != null
                && "true".equalsIgnoreCase(settings.get(REQUIRED_KEY).strip());
        List<String> publishers = new ArrayList<>();
        String raw = settings.get(PUBLISHERS_KEY);
        if (raw != null) {
            for (String part : raw.split(",")) {
                String id = part.strip();
                if (!id.isEmpty() && !publishers.contains(id)) {
                    publishers.add(id);
                }
            }
        }
        return new SigningPolicy(required, publishers);
    }

    /** True when the publisher is accepted by the organization's allowlist. */
    public boolean publisherAllowed(String publisherId) {
        return allowedPublishers.isEmpty() || (publisherId != null && allowedPublishers.contains(publisherId));
    }
}
