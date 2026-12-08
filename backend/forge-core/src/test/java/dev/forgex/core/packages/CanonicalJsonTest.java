package dev.forgex.core.packages;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

class CanonicalJsonTest {

    @Test
    void sortsObjectKeysRecursivelyAndPreservesArrayOrder() {
        JsonNode node = Json.parseJson(
                "{\"z\": {\"b\": 1, \"a\": [3, 1, 2]}, \"a\": \"x\", \"n\": 10.50, \"t\": true, \"e\": null}");

        String canonical = CanonicalJson.serialize(node);

        assertThat(canonical).isEqualTo("{\"a\":\"x\",\"e\":null,\"n\":10.5,\"t\":true,\"z\":{\"a\":[3,1,2],\"b\":1}}");
    }

    @Test
    void sameContentInDifferentKeyOrderProducesIdenticalOutput() {
        JsonNode first = Json.parseJson("{\"a\":1,\"b\":{\"y\":2,\"x\":3}}");
        JsonNode second = Json.parseJson("{\"b\":{\"x\":3,\"y\":2},\"a\":1}");

        assertThat(CanonicalJson.serialize(first)).isEqualTo(CanonicalJson.serialize(second));
    }
}
