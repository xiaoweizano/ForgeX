package dev.forgex.app.catalog;

import dev.forgex.common.hash.Sha256;
import dev.forgex.core.catalog.CatalogParsers;
import dev.forgex.core.catalog.ports.CapabilityDefinitionRepository;
import dev.forgex.core.catalog.ports.CompatibilityCatalogRepository;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;

/**
 * Seeds the official capability taxonomy and the active compatibility catalog from the core
 * classpath. Idempotent: capability rows are keyed by (id, catalogVersion); the compatibility
 * snapshot is keyed by version. A newer catalog version replaces the ACTIVE flag.
 */
public class CatalogSeeder {

    private static final Logger log = LoggerFactory.getLogger(CatalogSeeder.class);

    private final CapabilityDefinitionRepository capabilityRepository;
    private final CompatibilityCatalogRepository compatibilityRepository;
    private final AtomicBoolean seeded = new AtomicBoolean(false);

    public CatalogSeeder(
            CapabilityDefinitionRepository capabilityRepository,
            CompatibilityCatalogRepository compatibilityRepository) {
        this.capabilityRepository = capabilityRepository;
        this.compatibilityRepository = compatibilityRepository;
    }

    public void seed() {
        if (!seeded.compareAndSet(false, true)) {
            return;
        }
        seedCapabilities();
        seedCompatibility();
    }

    private void seedCapabilities() {
        try {
            byte[] content = new ClassPathResource("catalog/capabilities.yaml")
                    .getInputStream()
                    .readAllBytes();
            var root = CatalogParsers.parseYaml(content);
            String catalogVersion = CatalogParsers.catalogVersion(root);
            int inserted = 0;
            for (var definition : CatalogParsers.parseCapabilities(root, catalogVersion)) {
                if (capabilityRepository.insertIfAbsent(definition)) {
                    inserted++;
                }
            }
            log.info(
                    "Capability catalog {} seeded ({} new, {} known).",
                    catalogVersion,
                    inserted,
                    CatalogParsers.parseCapabilities(root, catalogVersion).size());
        } catch (Exception e) {
            throw new IllegalStateException("Could not seed the capability catalog", e);
        }
    }

    private void seedCompatibility() {
        try {
            byte[] content = new ClassPathResource("catalog/compatibility.yaml")
                    .getInputStream()
                    .readAllBytes();
            var root = CatalogParsers.parseYaml(content);
            String catalogVersion = CatalogParsers.catalogVersion(root);
            String contentJson =
                    dev.forgex.core.packages.CanonicalJson.serialize(dev.forgex.core.packages.Json.parseYaml(
                            new String(content, java.nio.charset.StandardCharsets.UTF_8)));
            boolean activated = compatibilityRepository.publish(
                    catalogVersion, contentJson, Sha256.hex(contentJson), System.currentTimeMillis());
            if (activated) {
                log.info("Compatibility catalog {} published and activated.", catalogVersion);
            } else {
                log.info("Compatibility catalog {} already known; activation unchanged.", catalogVersion);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Could not seed the compatibility catalog", e);
        }
    }
}
