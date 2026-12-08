package dev.forgex.app.packages;

import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.ImportCommand;
import dev.forgex.core.packages.PackageImportService;
import dev.forgex.core.packages.PackageSourceType;
import dev.forgex.core.packages.PackageType;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Seeds the built-in official packages (OFFICIAL + ENABLED, ADR-014) from classpath resources on
 * startup. Seeding is idempotent: identical archives are skipped, differing archives for the same
 * (id, version) fail startup because package versions are immutable (ADR-013).
 */
public class BuiltinPackageSeeder {

    private static final Logger log = LoggerFactory.getLogger(BuiltinPackageSeeder.class);

    private final PackageImportService importService;
    private final PathMatchingResourcePatternResolver resolver;

    public BuiltinPackageSeeder(PackageImportService importService) {
        this(importService, new PathMatchingResourcePatternResolver());
    }

    BuiltinPackageSeeder(PackageImportService importService, PathMatchingResourcePatternResolver resolver) {
        this.importService = importService;
        this.resolver = resolver;
    }

    public void seed() {
        seedType(PackageType.PROVIDER);
        seedType(PackageType.TEMPLATE);
    }

    private void seedType(PackageType type) {
        String location = "classpath*:builtin-packages/" + type.apiName() + "s/**";
        // Built-in packages live in per-package subdirectories (builtin-packages/<type>/<packageId
        // final segment>/...). Files directly under the type directory (no subdirectory) are kept
        // for compatibility with the original single-package layout.
        Map<String, Map<String, byte[]>> groups = new LinkedHashMap<>();
        try {
            for (Resource resource : resolver.getResources(location)) {
                String filename = resource.getFilename();
                if (filename == null || !resource.isReadable()) {
                    continue;
                }
                String relative = relativePath(resource, type);
                if (relative == null) {
                    continue;
                }
                int separator = relative.indexOf('/');
                String group = separator < 0 ? "" : relative.substring(0, separator);
                String inner = separator < 0 ? relative : relative.substring(separator + 1);
                groups.computeIfAbsent(group, key -> new LinkedHashMap<>())
                        .put(inner, resource.getInputStream().readAllBytes());
            }
            if (groups.isEmpty() || groups.values().stream().allMatch(Map::isEmpty)) {
                log.warn("No built-in {} packages found at {}", type.apiName(), location);
                return;
            }
            for (Map.Entry<String, Map<String, byte[]>> group : groups.entrySet()) {
                seedGroup(type, group.getValue());
            }
        } catch (Exception e) {
            if (e instanceof dev.forgex.core.packages.PackageInvalidException invalid) {
                log.error(
                        "Built-in {} package seeding failed. Archive entries: {} / diagnostics: {}",
                        type.apiName(),
                        groups.values().stream()
                                .flatMap(map -> map.keySet().stream())
                                .toList(),
                        invalid.report().diagnostics(),
                        invalid);
                throw invalid;
            }
            if (e instanceof ForgeXException forgeXException) {
                throw forgeXException;
            }
            throw new IllegalStateException("Could not seed built-in " + type.apiName() + " packages", e);
        }
    }

    private void seedGroup(PackageType type, Map<String, byte[]> files) throws java.io.IOException {
        if (files.isEmpty()) {
            return;
        }
        mergeReferencedFiles(type, files);
        byte[] archive = dev.forgex.core.packages.DeterministicZip.build(files);
        ImportCommand command =
                new ImportCommand(type, archive, null, PackageSourceType.BUILTIN, null, null, "system", null, true);
        var result = importService.importPackage(command);
        if (result.idempotent()) {
            log.info(
                    "Built-in {} package {} already installed; seed skipped.",
                    type.apiName(),
                    result.record().packageId());
        } else {
            log.info(
                    "Seeded built-in {} package {} version {}.",
                    type.apiName(),
                    result.record().packageId(),
                    result.record().version());
        }
    }

    private String relativePath(Resource resource, PackageType type) throws java.io.IOException {
        String uri = resource.getURL().toString();
        String marker = "builtin-packages/" + type.apiName() + "s/";
        int index = uri.lastIndexOf(marker);
        if (index < 0) {
            return null;
        }
        return uri.substring(index + marker.length());
    }

    /**
     * Jar archivers drop some dotfiles (for example .gitignore) from packaged resources, but
     * manifests reference them. The manifest is the source of truth: any referenced file missing
     * from the pattern enumeration is loaded explicitly. Single-resource classpath lookups are not
     * subject to the archiver exclusion.
     */
    private void mergeReferencedFiles(PackageType type, Map<String, byte[]> files) throws java.io.IOException {
        byte[] manifestBytes = files.get(type.manifestFilename());
        if (manifestBytes == null) {
            return;
        }
        var manifest = dev.forgex.core.packages.Json.parseYaml(
                new String(manifestBytes, java.nio.charset.StandardCharsets.UTF_8));
        java.util.List<String> referenced = new java.util.ArrayList<>();
        referenced.add(manifest.path("configurationSchema").asText(null));
        referenced.add(manifest.path("parametersSchema").asText(null));
        manifest.path("generation")
                .path("contributions")
                .forEach(item -> referenced.add(item.path("source").asText(null)));
        manifest.path("files")
                .forEach(item -> referenced.add(item.path("source").asText(null)));
        referenced.add(manifest.path("tests").path("fixtureParameters").asText(null));
        referenced.add(manifest.path("tests").path("expectedTree").asText(null));

        for (String path : referenced) {
            if (path == null || path.isBlank() || files.containsKey(path)) {
                continue;
            }
            Resource resource = resolver.getResource("classpath*:builtin-packages/" + type.apiName() + "s/" + path);
            if (resource.exists() && resource.isReadable()) {
                files.put(path, resource.getInputStream().readAllBytes());
            }
        }
    }
}
