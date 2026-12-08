package dev.forgex.common.id;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class UlidIdGeneratorTest {

    private final UlidIdGenerator generator = new UlidIdGenerator();

    @Test
    void generatesValidUniqueUlids() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1_000; i++) {
            String id = generator.generate();
            assertThat(Ulids.isValid(id)).as("valid ULID: %s", id).isTrue();
            assertThat(seen.add(id)).as("unique ULID: %s", id).isTrue();
        }
    }

    @Test
    void rejectsInvalidUlids() {
        assertThat(Ulids.isValid(null)).isFalse();
        assertThat(Ulids.isValid("")).isFalse();
        assertThat(Ulids.isValid("01JG8WX4C8Y4K7M2R5T9V3B6Q")).isFalse();
        assertThat(Ulids.isValid("01JG8WX4C8Y4K7M2R5T9V3B6QL")).isFalse();
        assertThatThrownBy(() -> Ulids.requireValid("bad", "id"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("id");
    }
}
