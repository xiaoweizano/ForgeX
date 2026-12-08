package dev.forgex.core.resolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.core.packages.SemVer;
import org.junit.jupiter.api.Test;

class VersionRangeTest {

    private static SemVer v(String value) {
        return SemVer.parse(value);
    }

    @Test
    void exactMatchesOnlyThatVersion() {
        VersionRange range = VersionRange.parse("1.46.0");
        assertThat(range.matches(v("1.46.0"))).isTrue();
        assertThat(range.matches(v("1.46.1"))).isFalse();
    }

    @Test
    void wildcardMatchesWithinBounds() {
        assertThat(VersionRange.parse("3.5.x").matches(v("3.5.16"))).isTrue();
        assertThat(VersionRange.parse("3.5.x").matches(v("3.6.0"))).isFalse();
        assertThat(VersionRange.parse("3.5.x").matches(v("3.5.0"))).isTrue();
        assertThat(VersionRange.parse("*").matches(v("0.1.0"))).isTrue();
        assertThat(VersionRange.parse("*").matches(v("99.0.0"))).isTrue();
    }

    @Test
    void caretAndTildeRanges() {
        assertThat(VersionRange.parse("^1.2.3").matches(v("1.9.9"))).isTrue();
        assertThat(VersionRange.parse("^1.2.3").matches(v("2.0.0"))).isFalse();
        assertThat(VersionRange.parse("^1.2.3").matches(v("1.2.2"))).isFalse();
        assertThat(VersionRange.parse("~1.2.3").matches(v("1.2.9"))).isTrue();
        assertThat(VersionRange.parse("~1.2.3").matches(v("1.3.0"))).isFalse();
    }

    @Test
    void comparatorSetsRequireAllComparators() {
        VersionRange range = VersionRange.parse(">=3.5.0 <3.6.0");
        assertThat(range.matches(v("3.5.16"))).isTrue();
        assertThat(range.matches(v("3.6.0"))).isFalse();
        assertThat(range.matches(v("3.4.99"))).isFalse();
    }

    @Test
    void prereleasesAreExcludedUnlessExplicitlyReferenced() {
        assertThat(VersionRange.parse("1.0.0").matches(v("1.0.0-rc.1"))).isFalse();
        assertThat(VersionRange.parse(">=1.0.0").matches(v("1.1.0-rc.1"))).isFalse();
        assertThat(VersionRange.parse("1.1.0-rc.1").matches(v("1.1.0-rc.1"))).isTrue();
        assertThat(VersionRange.parse(">=1.1.0-rc.1").matches(v("1.1.0-rc.2"))).isTrue();
    }

    @Test
    void rejectsInvalidExpressions() {
        assertThatThrownBy(() -> VersionRange.parse("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VersionRange.parse("abc")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VersionRange.parse("1.2.x-rc.1")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VersionRange.parse("x.2.3")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VersionRange.parse("^")).isInstanceOf(IllegalArgumentException.class);
        assertThat(VersionRange.parse("  3.5.16 ").expression()).isEqualTo("3.5.16");
    }
}
