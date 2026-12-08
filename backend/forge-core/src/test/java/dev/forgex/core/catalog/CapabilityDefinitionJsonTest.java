package dev.forgex.core.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.core.packages.Json;
import org.junit.jupiter.api.Test;

class CapabilityDefinitionJsonTest {

    @Test
    void roundTripsThroughJson() {
        CapabilityDefinition definition = new CapabilityDefinition(
                "web",
                "Web Application",
                "A running HTTP application.",
                "system-foundation",
                "active",
                "provider-or-template",
                true,
                false,
                java.util.List.of("embedded-http-server"),
                java.util.List.of("embedded-http-server"),
                "V1",
                "2026.12.1");

        String json = Json.toJson(definition);
        CapabilityDefinition back = Json.convert(Json.parseJson(json), CapabilityDefinition.class);

        assertThat(back).isEqualTo(definition);
    }
}
