package dev.forgex.core.packages.git;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import org.junit.jupiter.api.Test;

/** Validation rules for Git package sources (ADR-015). */
class GitSourceTest {

    private static final String SHA = "1234567890abcdef1234567890abcdef12345678";

    @Test
    void acceptsHttpsRepositoryWithFullSha() {
        GitSource source = GitSource.parse("https://example.com/org/repo.git", SHA.toUpperCase(), true);
        assertThat(source.repositoryUrl()).isEqualTo("https://example.com/org/repo.git");
        assertThat(source.commit()).isEqualTo(SHA);
    }

    @Test
    void acceptsFileUrlInLocalMode() {
        GitSource source = GitSource.parse("file:///C:/repos/pkg", SHA, true);
        assertThat(source.commit()).isEqualTo(SHA);
    }

    @Test
    void rejectsFileUrlInServerMode() {
        assertThatThrownBy(() -> GitSource.parse("file:///repos/pkg", SHA, false))
                .isInstanceOfSatisfying(
                        ForgeXException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.VALIDATION_FAILED))
                .hasMessageContaining("local runtime mode");
    }

    @Test
    void rejectsPlainHttp() {
        assertThatThrownBy(() -> GitSource.parse("http://example.com/repo.git", SHA, true))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("https://");
    }

    @Test
    void rejectsUnsupportedSchemes() {
        for (String url : new String[] {"ssh://example.com/repo.git", "git://example.com/repo.git"}) {
            assertThatThrownBy(() -> GitSource.parse(url, SHA, true))
                    .isInstanceOf(ForgeXException.class)
                    .hasMessageContaining("not supported");
        }
    }

    @Test
    void rejectsMissingScheme() {
        assertThatThrownBy(() -> GitSource.parse("example.com/repo.git", SHA, true))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("scheme");
    }

    @Test
    void rejectsEmbeddedCredentials() {
        assertThatThrownBy(() -> GitSource.parse("https://user:secret@example.com/repo.git", SHA, true))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("credentials");
    }

    @Test
    void rejectsQueryAndFragment() {
        assertThatThrownBy(() -> GitSource.parse("https://example.com/repo.git?token=x", SHA, true))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("query or fragment");
        assertThatThrownBy(() -> GitSource.parse("https://example.com/repo.git#frag", SHA, true))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("query or fragment");
    }

    @Test
    void rejectsRefsInsteadOfFullSha() {
        for (String commit : new String[] {"main", "v1.0.0", "1234567", SHA.substring(0, 8)}) {
            assertThatThrownBy(() -> GitSource.parse("https://example.com/repo.git", commit, true))
                    .isInstanceOf(ForgeXException.class)
                    .hasMessageContaining("full 40- or 64-character");
        }
    }

    @Test
    void acceptsSha256CommitLength() {
        GitSource source = GitSource.parse("https://example.com/repo.git", "a".repeat(64), true);
        assertThat(source.commit()).isEqualTo("a".repeat(64));
    }

    @Test
    void rejectsBlankInputs() {
        assertThatThrownBy(() -> GitSource.parse("  ", SHA, true))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("repository URL");
        assertThatThrownBy(() -> GitSource.parse("https://example.com/repo.git", "  ", true))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("commit SHA is required");
        assertThatThrownBy(() -> GitSource.parse(null, SHA, true))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("repository URL");
    }
}
