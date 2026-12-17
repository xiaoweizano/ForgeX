package dev.forgex.core.generator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Deterministic {@code .properties} structured merge for the config-properties slot. */
class PropertiesMergeSupportTest {

    private static byte[] props(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void mergesBaseWithFragmentsAndOverridesEarlierKeys() {
        byte[] base = props("server.port=8080\nspring.application.name=demo\n");
        byte[] fragmentOne = props("# provider one\nsa-token.enabled=true\nserver.port=9090\n");
        byte[] fragmentTwo = props("! provider two\nsa-token.timeout=86400\n");

        byte[] merged = PropertiesMergeSupport.merge(
                "src/main/resources/application.properties", base, List.of(fragmentOne, fragmentTwo));

        String text = new String(merged, StandardCharsets.UTF_8);
        // Later fragments override the base; output is key-sorted for determinism.
        assertThat(text)
                .isEqualTo(
                        "sa-token.enabled=true\nsa-token.timeout=86400\nserver.port=9090\nspring.application.name=demo\n");
    }

    @Test
    void outputIsDeterministicAcrossInvocations() {
        byte[] base = props("b=2\na=1\n");
        byte[] fragment = props("c=3\n");
        byte[] first = PropertiesMergeSupport.merge("application.properties", base, List.of(fragment));
        byte[] second = PropertiesMergeSupport.merge("application.properties", base, List.of(fragment));
        assertThat(first).isEqualTo(second);
    }

    @Test
    void escapesDelimitersAndControlCharacters() throws java.io.IOException {
        byte[] base = new byte[0];
        // An escaped space inside the key survives the round trip; leading whitespace before a key
        // is separator syntax and is normalized away by java.util.Properties parsing.
        byte[] fragment = props("password=a=b:c\nmessage=line1\\nline2\nspaced\\ key=v\n");

        byte[] merged = PropertiesMergeSupport.merge("application.properties", base, List.of(fragment));

        String text = new String(merged, StandardCharsets.UTF_8);
        assertThat(text)
                .contains("password=a=b:c\n")
                .contains("message=line1\\nline2\n")
                .contains("spaced\\ key=v\n");
        // Round-trip: the escaped output parses back to the original values.
        java.util.Properties roundTrip = new java.util.Properties();
        try {
            roundTrip.load(new java.io.StringReader(text));
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        assertThat(roundTrip.getProperty("password")).isEqualTo("a=b:c");
        assertThat(roundTrip.getProperty("message")).isEqualTo("line1\nline2");
        assertThat(roundTrip.getProperty("spaced key")).isEqualTo("v");
    }

    @Test
    void rejectsMalformedUnicodeEscapes() {
        byte[] base = props("key=bad \\uZZZZ escape\n");

        assertThatThrownBy(() -> PropertiesMergeSupport.merge("application.properties", base, List.of()))
                .isInstanceOf(GenerationException.class)
                .hasMessageContaining("not a valid .properties document");
    }

    @Test
    void emptyBaseYieldsOnlyFragmentKeys() {
        byte[] merged =
                PropertiesMergeSupport.merge("application.properties", new byte[0], List.of(props("only=true\n")));
        assertThat(new String(merged, StandardCharsets.UTF_8)).isEqualTo("only=true\n");
    }
}
