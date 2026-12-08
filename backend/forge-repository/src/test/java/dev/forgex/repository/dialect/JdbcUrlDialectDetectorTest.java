package dev.forgex.repository.dialect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.core.platform.DatabaseDialect;
import org.junit.jupiter.api.Test;

class JdbcUrlDialectDetectorTest {

    @Test
    void detectsSupportedDialects() {
        assertThat(JdbcUrlDialectDetector.detect("jdbc:sqlite:./data/forgex.db"))
                .isEqualTo(DatabaseDialect.SQLITE);
        assertThat(JdbcUrlDialectDetector.detect("JDBC:SQLITE:file:test?mode=memory"))
                .isEqualTo(DatabaseDialect.SQLITE);
        assertThat(JdbcUrlDialectDetector.detect("jdbc:postgresql://localhost:5432/forgex"))
                .isEqualTo(DatabaseDialect.POSTGRESQL);
    }

    @Test
    void rejectsUnknownOrBlankUrlsWithoutLeakingCredentials() {
        assertThatThrownBy(() -> JdbcUrlDialectDetector.detect("jdbc:mysql://localhost/db"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unsupported JDBC URL scheme")
                .hasNoCause();
        assertThatThrownBy(() -> JdbcUrlDialectDetector.detect(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JdbcUrlDialectDetector.detect(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
