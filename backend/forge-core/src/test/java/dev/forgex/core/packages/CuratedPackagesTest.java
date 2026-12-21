package dev.forgex.core.packages;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.resolver.TestRepositories;
import org.junit.jupiter.api.Test;

/** V2.2 curated packages: settings parsing, curated flag and curated-first ordering. */
class CuratedPackagesTest {

    @Test
    void parsesOnlyTrueCuratedSettings() {
        CuratedPackages curated = CuratedPackages.parse(java.util.Map.of(
                CuratedPackages.PROVIDER_PREFIX + "org.example.auth",
                "true",
                CuratedPackages.TEMPLATE_PREFIX + "org.example.template",
                " TRUE ",
                CuratedPackages.PROVIDER_PREFIX + "org.example.other",
                "false",
                "unrelated.key",
                "true"));

        assertThat(curated.providers()).containsExactly("org.example.auth");
        assertThat(curated.templates()).containsExactly("org.example.template");
        assertThat(curated.enabled()).isTrue();
        assertThat(curated.isCurated(PackageType.PROVIDER, "org.example.auth")).isTrue();
        assertThat(curated.isCurated(PackageType.PROVIDER, "org.example.other")).isFalse();
        assertThat(curated.isCurated(PackageType.TEMPLATE, "org.example.template"))
                .isTrue();
    }

    @Test
    void disabledCurationHasNoEntries() {
        CuratedPackages curated = CuratedPackages.disabled();

        assertThat(curated.enabled()).isFalse();
        assertThat(curated.isCurated(PackageType.PROVIDER, "org.example.auth")).isFalse();
        assertThat(curated.toSettingMap()).isEmpty();
    }

    @Test
    void catalogMarksCuratedPackagesAndSortsThemFirst() {
        TestRepositories repositories = new TestRepositories();
        for (String id : new String[] {"org.example.auth-a", "org.example.auth-b"}) {
            repositories.installProvider(TestRepositories.providerRecord("""
                    {"id":"%s","version":"1.0.0","name":"Example","description":"Example.",
                     "license":"Apache-2.0","category":"identity","minimumForgeXVersion":"0.1.0",
                     "capabilities":[{"id":"authentication","features":[]}],
                     "generation":{"contributions":[],"scaffolding":[]}}
                    """.formatted(id)));
        }
        CuratedPackages curated = new CuratedPackages(java.util.Set.of("org.example.auth-b"), java.util.Set.of());
        PackageCatalogService service = new PackageCatalogService(
                repositories.providerRepository(), repositories.templateRepository(), () -> curated);
        var viewer = PackageCatalogService.CatalogViewer.localOperator();

        var all = service.listProviders(new dev.forgex.core.shared.PageRequest(1, 20), null, null, null, viewer);
        assertThat(all.items()).hasSize(2);
        // Curated packages sort first even when their id sorts later.
        assertThat(all.items().get(0).packageId()).isEqualTo("org.example.auth-b");
        assertThat(all.items().get(0).curated()).isTrue();
        assertThat(all.items().get(1).curated()).isFalse();

        var onlyCurated = service.listProviders(
                new dev.forgex.core.shared.PageRequest(1, 20), null, null, null, null, null, true, viewer);
        assertThat(onlyCurated.items()).hasSize(1);
        assertThat(onlyCurated.items().get(0).packageId()).isEqualTo("org.example.auth-b");
        assertThat(onlyCurated.totalItems()).isEqualTo(1);

        var onlyPlain = service.listProviders(
                new dev.forgex.core.shared.PageRequest(1, 20), null, null, null, null, null, false, viewer);
        assertThat(onlyPlain.items()).hasSize(1);
        assertThat(onlyPlain.items().get(0).packageId()).isEqualTo("org.example.auth-a");
    }
}
