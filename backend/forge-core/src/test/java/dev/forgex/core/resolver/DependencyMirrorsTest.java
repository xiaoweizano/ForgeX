package dev.forgex.core.resolver;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** V2.1 organization dependency mirrors: setting parsing and URL safety validation. */
class DependencyMirrorsTest {

    @Test
    void parsesSortedMirrorsAndSkipsMalformedEntries() {
        DependencyMirrors mirrors = DependencyMirrors.parse(Map.of(
                DependencyMirrors.PREFIX + "zeta",
                "https://repo.zeta.example/maven",
                DependencyMirrors.PREFIX + "acme",
                "https://repo.acme.example/repository/maven-public",
                DependencyMirrors.PREFIX + "Bad_Id",
                "https://repo.bad.example/maven",
                DependencyMirrors.PREFIX + "creds",
                "https://user:pass@repo.creds.example/maven",
                "unrelated.key",
                "ignored"));

        assertThat(mirrors.enabled()).isTrue();
        assertThat(mirrors.mirrors()).extracting(DependencyMirrors.Mirror::id).containsExactly("acme", "zeta");
        assertThat(mirrors.mirrors().get(0).url()).isEqualTo("https://repo.acme.example/repository/maven-public");
    }

    @Test
    void rejectsUnsafeOrMalformedUrls() {
        assertThat(DependencyMirrors.validUrl("https://repo.example/maven")).isTrue();
        assertThat(DependencyMirrors.validUrl("http://10.0.0.5:8081/repository/maven"))
                .isTrue();
        assertThat(DependencyMirrors.validUrl("file:///etc/passwd")).isFalse();
        assertThat(DependencyMirrors.validUrl("ftp://repo.example/maven")).isFalse();
        assertThat(DependencyMirrors.validUrl("https://user:pw@repo.example/maven"))
                .isFalse();
        assertThat(DependencyMirrors.validUrl("https://repo.example/maven?token=abc"))
                .isFalse();
        assertThat(DependencyMirrors.validUrl("https://repo.example/maven#frag"))
                .isFalse();
        assertThat(DependencyMirrors.validUrl("not a url")).isFalse();
        assertThat(DependencyMirrors.validUrl("")).isFalse();
        assertThat(DependencyMirrors.validUrl(null)).isFalse();
    }

    @Test
    void validatesMirrorIds() {
        assertThat(DependencyMirrors.validId("acme")).isTrue();
        assertThat(DependencyMirrors.validId("acme-releases-1")).isTrue();
        assertThat(DependencyMirrors.validId("Acme")).isFalse();
        assertThat(DependencyMirrors.validId("a".repeat(33))).isFalse();
        assertThat(DependencyMirrors.validId("bad_id")).isFalse();
        assertThat(DependencyMirrors.validId(null)).isFalse();
    }

    @Test
    void capsTheMirrorCountAndDisabledHasNoMirrors() {
        assertThat(DependencyMirrors.disabled().enabled()).isFalse();
        assertThat(DependencyMirrors.disabled().mirrors()).isEmpty();

        Map<String, String> many = new java.util.HashMap<>();
        for (int i = 0; i < DependencyMirrors.MAX_MIRRORS + 3; i++) {
            many.put(DependencyMirrors.PREFIX + "mirror" + i, "https://repo" + i + ".example/maven");
        }
        assertThat(DependencyMirrors.parse(many).mirrors()).hasSize(DependencyMirrors.MAX_MIRRORS);
    }
}
