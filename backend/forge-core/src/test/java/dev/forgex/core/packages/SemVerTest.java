package dev.forgex.core.packages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SemVerTest {

    @Test
    void parsesStrictSemVer() {
        SemVer version = SemVer.parse("1.46.0");
        assertThat(version.major()).isEqualTo(1);
        assertThat(version.minor()).isEqualTo(46);
        assertThat(version.patch()).isEqualTo(0);
        assertThat(version.isPrerelease()).isFalse();

        SemVer pre = SemVer.parse("2.0.0-rc.1+build.5");
        assertThat(pre.isPrerelease()).isTrue();
        assertThat(pre.prerelease()).isEqualTo("rc.1");
        assertThat(pre).hasToString("2.0.0-rc.1+build.5");
    }

    @Test
    void rejectsLooseVersions() {
        assertThatThrownBy(() -> SemVer.parse("1.0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SemVer.parse("v1.0.0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SemVer.parse("01.0.0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SemVer.parse(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SemVer.parse(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ordersPerSpec() {
        List<String> ordered = new ArrayList<>(List.of(
                "1.0.0-alpha",
                "1.0.0-alpha.1",
                "1.0.0-alpha.beta",
                "1.0.0-beta",
                "1.0.0-beta.2",
                "1.0.0-beta.11",
                "1.0.0-rc.1",
                "1.0.0",
                "1.0.1",
                "1.1.0",
                "2.0.0"));
        List<String> sorted = new ArrayList<>(ordered);
        sorted.sort((a, b) -> SemVer.parse(a).compareTo(SemVer.parse(b)));
        assertThat(sorted).isEqualTo(ordered);
        assertThat(SemVer.parse("1.0.0+b1")).isEqualTo(SemVer.parse("1.0.0+b2"));
        assertThat(SemVer.parse("1.0.0+b1")).hasSameHashCodeAs(SemVer.parse("1.0.0+b2"));
    }
}
