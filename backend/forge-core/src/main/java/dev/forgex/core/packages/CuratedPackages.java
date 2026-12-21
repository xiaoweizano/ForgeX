package dev.forgex.core.packages;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Curated (featured) packages (V2.2): administrators mark installed package ids as curated so the
 * catalog promotes them (badge, curated-first ordering and a {@code curated} filter). Stored as
 * {@code curated.package.provider.<id>} / {@code curated.package.template.<id>} platform settings.
 */
public record CuratedPackages(Set<String> providers, Set<String> templates) {

    public static final String PROVIDER_PREFIX = "curated.package.provider.";
    public static final String TEMPLATE_PREFIX = "curated.package.template.";

    public CuratedPackages {
        providers = Set.copyOf(providers == null ? Set.of() : providers);
        templates = Set.copyOf(templates == null ? Set.of() : templates);
    }

    public static CuratedPackages disabled() {
        return new CuratedPackages(Set.of(), Set.of());
    }

    /** Parses the curation settings; values other than "true" are ignored. */
    public static CuratedPackages parse(Map<String, String> settings) {
        Set<String> providers = new TreeSet<>();
        Set<String> templates = new TreeSet<>();
        if (settings != null) {
            settings.forEach((key, value) -> {
                if (key == null || value == null || !"true".equalsIgnoreCase(value.strip())) {
                    return;
                }
                if (key.startsWith(PROVIDER_PREFIX)) {
                    String id = key.substring(PROVIDER_PREFIX.length()).strip();
                    if (!id.isEmpty()) {
                        providers.add(id);
                    }
                } else if (key.startsWith(TEMPLATE_PREFIX)) {
                    String id = key.substring(TEMPLATE_PREFIX.length()).strip();
                    if (!id.isEmpty()) {
                        templates.add(id);
                    }
                }
            });
        }
        return new CuratedPackages(providers, templates);
    }

    public boolean isCurated(PackageType type, String packageId) {
        return type == PackageType.PROVIDER ? providers.contains(packageId) : templates.contains(packageId);
    }

    public boolean enabled() {
        return !providers.isEmpty() || !templates.isEmpty();
    }

    /** Settings entries representing this curation (keys to value "true"). */
    public Map<String, String> toSettingMap() {
        Map<String, String> map = new LinkedHashMap<>();
        providers.forEach(id -> map.put(PROVIDER_PREFIX + id, "true"));
        templates.forEach(id -> map.put(TEMPLATE_PREFIX + id, "true"));
        return map;
    }
}
