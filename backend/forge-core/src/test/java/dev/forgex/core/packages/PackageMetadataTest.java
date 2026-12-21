package dev.forgex.core.packages;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.resolver.TestRepositories;
import org.junit.jupiter.api.Test;

/** V2.2 catalog discovery metadata: license, publisher, deprecation and metadata filters. */
class PackageMetadataTest {

    private static final String BASE_MANIFEST = """
            {"id":"org.example.auth","version":"1.0.0","name":"Example Auth","description":"Example.",
             "license":"Apache-2.0","category":"identity","minimumForgeXVersion":"0.1.0",
             "capabilities":[{"id":"authentication","features":[]}],
             %s
             "generation":{"contributions":[],"scaffolding":[]}}
            """;

    private static String manifestWith(String extra) {
        return BASE_MANIFEST.formatted(extra);
    }

    @Test
    void extractsLicensePublisherAndDeprecationFromTheManifest() {
        ProviderPackageRecord record = TestRepositories.providerRecord(manifestWith("""
                "signing":{"publisherId":"com.acme.publishing","keyId":"k-12345678","algorithm":"SHA256withRSA","signature":"AAAA"},
                "deprecation":{"status":"deprecated","message":"Use the v2 provider.","replacementId":"org.example.auth-v2"},
                """));

        PackageMetadata metadata = PackageMetadata.from(record);

        assertThat(metadata.license()).isEqualTo("Apache-2.0");
        assertThat(metadata.publisherId()).isEqualTo("com.acme.publishing");
        assertThat(metadata.deprecationStatus()).isEqualTo("deprecated");
        assertThat(metadata.deprecationMessage()).isEqualTo("Use the v2 provider.");
        assertThat(metadata.replacementId()).isEqualTo("org.example.auth-v2");
        assertThat(metadata.deprecated()).isTrue();
    }

    @Test
    void manifestsWithoutMetadataYieldEmptyMetadata() {
        PackageMetadata metadata = PackageMetadata.from(TestRepositories.providerRecord(manifestWith("")));

        assertThat(metadata.publisherId()).isNull();
        assertThat(metadata.deprecationStatus()).isNull();
        assertThat(metadata.deprecated()).isFalse();
        assertThat(metadata.license()).isEqualTo("Apache-2.0");
    }

    @Test
    void catalogFiltersByPublisherAndLicense() {
        TestRepositories repositories = new TestRepositories();
        repositories.installProvider(
                TestRepositories.providerRecord(manifestWith("""
                        "signing":{"publisherId":"com.acme.publishing","keyId":"k-12345678","algorithm":"SHA256withRSA","signature":"AAAA"},
                        """).replace("org.example.auth", "org.example.auth-a")));
        repositories.installProvider(TestRepositories.providerRecord(manifestWith("")
                .replace("org.example.auth", "org.example.auth-b")
                .replace("Apache-2.0", "MIT")));
        PackageCatalogService service =
                new PackageCatalogService(repositories.providerRepository(), repositories.templateRepository());
        var viewer = PackageCatalogService.CatalogViewer.localOperator();

        assertThat(service.listProviders(new dev.forgex.core.shared.PageRequest(1, 20), null, null, null, viewer)
                        .items())
                .hasSize(2);
        assertThat(service.listProviders(
                                new dev.forgex.core.shared.PageRequest(1, 20),
                                null,
                                null,
                                null,
                                "com.acme.publishing",
                                null,
                                viewer)
                        .items())
                .hasSize(1);
        assertThat(service.listProviders(
                                new dev.forgex.core.shared.PageRequest(1, 20), null, null, null, null, "mit", viewer)
                        .items())
                .hasSize(1);
        assertThat(service.listProviders(
                                new dev.forgex.core.shared.PageRequest(1, 20),
                                null,
                                null,
                                null,
                                "com.acme.publishing",
                                "MIT",
                                viewer)
                        .items())
                .isEmpty();
    }
}
