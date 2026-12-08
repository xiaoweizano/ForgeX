package dev.forgex.core.build;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BuildLogSanitizerTest {

    @Test
    void redactsCredentialsAndTokens() {
        String log = """
                [INFO] mvn -B package
                [INFO] Using https://user:hunter2@repo.example.com/maven2
                Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.payload.signature
                password=letmein api_key: sk-live-1234567890abcdefghijk
                token: ghp_abcdefghijklmnopqrstuvwxyz0123456789
                """;

        String sanitized = BuildLogSanitizer.sanitize(log);

        assertThat(sanitized).doesNotContain("hunter2");
        assertThat(sanitized).doesNotContain("eyJhbGciOiJIUzI1NiJ9");
        assertThat(sanitized).doesNotContain("letmein");
        assertThat(sanitized).doesNotContain("sk-live-1234567890abcdefghijk");
        assertThat(sanitized).doesNotContain("ghp_abcdefghijklmnopqrstuvwxyz0123456789");
        assertThat(sanitized).contains("https://[redacted]@repo.example.com/maven2");
        assertThat(sanitized).contains("[redacted]");
    }

    @Test
    void redactsWorkspacePathsAndTruncatesHugeLogs() {
        String log = "F:\\ForgeX\\data\\generations\\workspaces\\abc\\pom.xml\n" + "line\n".repeat(10_000);

        String sanitized = BuildLogSanitizer.sanitize(log);

        assertThat(sanitized).doesNotContain("F:\\ForgeX\\data\\generations");
        assertThat(sanitized).contains("[log truncated");
    }

    @Test
    void keepsOrdinaryBuildOutput() {
        String log = "[INFO] BUILD SUCCESS\n[INFO] Total time: 3.5 s\n";
        assertThat(BuildLogSanitizer.sanitize(log)).isEqualTo(log);
    }
}
