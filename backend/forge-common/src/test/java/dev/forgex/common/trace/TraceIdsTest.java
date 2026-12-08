package dev.forgex.common.trace;

import static org.assertj.core.api.Assertions.assertThat;

import dev.forgex.common.id.IdGenerator;
import org.junit.jupiter.api.Test;

class TraceIdsTest {

    private static final IdGenerator FIXED = () -> "01JG8WX4C8Y4K7M2R5T9V3B6QD";

    @Test
    void acceptsSafeIdentifiersWithinBounds() {
        assertThat(TraceIds.resolve("abc12345", FIXED)).isEqualTo("abc12345");
        assertThat(TraceIds.resolve("a".repeat(64), FIXED)).isEqualTo("a".repeat(64));
        assertThat(TraceIds.resolve("A-1_b.2x", FIXED)).isEqualTo("A-1_b.2x");
    }

    @Test
    void replacesUnsafeOrOutOfRangeIdentifiers() {
        assertThat(TraceIds.resolve(null, FIXED)).isEqualTo(FIXED.generate());
        assertThat(TraceIds.resolve("short", FIXED)).isEqualTo(FIXED.generate());
        assertThat(TraceIds.resolve("a".repeat(65), FIXED)).isEqualTo(FIXED.generate());
        assertThat(TraceIds.resolve("bad id with spaces", FIXED)).isEqualTo(FIXED.generate());
        assertThat(TraceIds.resolve("newline\ninjection", FIXED)).isEqualTo(FIXED.generate());
        assertThat(TraceIds.resolve("../../etc/passwd", FIXED)).isEqualTo(FIXED.generate());
    }
}
