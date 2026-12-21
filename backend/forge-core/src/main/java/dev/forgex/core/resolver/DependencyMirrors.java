package dev.forgex.core.resolver;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Organization dependency mirrors (V2.1): private Maven/Gradle repository mirrors declared by an
 * administrator as platform settings ({@code mirror.repository.<id>} = URL). Mirrors are frozen
 * into the generation plan (so plans stay immutable and reproducible) and injected into the
 * generated project's build files (Maven {@code <repositories>/<pluginRepositories>}, Gradle
 * {@code repositories { }}).
 */
public record DependencyMirrors(List<Mirror> mirrors) {

    public static final String PREFIX = "mirror.repository.";
    private static final Pattern ID_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9-]{0,31}$");
    public static final int MAX_MIRRORS = 10;

    public record Mirror(String id, String url) {}

    public DependencyMirrors {
        mirrors = List.copyOf(mirrors == null ? List.of() : mirrors);
    }

    public static DependencyMirrors disabled() {
        return new DependencyMirrors(List.of());
    }

    /** Parses mirror settings, skipping malformed entries (ids or URLs that do not validate). */
    public static DependencyMirrors parse(Map<String, String> settings) {
        if (settings == null) {
            return disabled();
        }
        Map<String, Mirror> parsed = new LinkedHashMap<>();
        settings.forEach((key, value) -> {
            if (key == null || !key.startsWith(PREFIX) || value == null) {
                return;
            }
            String id = key.substring(PREFIX.length()).strip();
            String url = value.strip();
            if (validId(id) && validUrl(url) && parsed.size() < MAX_MIRRORS) {
                parsed.put(id, new Mirror(id, url));
            }
        });
        List<Mirror> sorted = new ArrayList<>(parsed.values());
        sorted.sort(Comparator.comparing(Mirror::id));
        return new DependencyMirrors(sorted);
    }

    public boolean enabled() {
        return !mirrors.isEmpty();
    }

    public static boolean validId(String id) {
        return id != null && ID_PATTERN.matcher(id).matches();
    }

    /**
     * Mirrors must be plain http(s) URLs without embedded credentials, query strings or fragments —
     * the URL is written into generated build files and stored in plans, so it must be safe to
     * echo.
     */
    public static boolean validUrl(String url) {
        if (url == null || url.isBlank() || url.length() > 500) {
            return false;
        }
        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            return ("https".equals(scheme) || "http".equals(scheme))
                    && uri.getHost() != null
                    && !uri.getHost().isBlank()
                    && uri.getUserInfo() == null
                    && uri.getQuery() == null
                    && uri.getFragment() == null;
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
