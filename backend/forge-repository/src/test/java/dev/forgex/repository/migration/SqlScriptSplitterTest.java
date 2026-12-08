package dev.forgex.repository.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class SqlScriptSplitterTest {

    @Test
    void splitsSimpleStatementsAndIgnoresEmptyOnes() {
        assertThat(SqlScriptSplitter.split("CREATE TABLE a (id INTEGER); ;\nCREATE TABLE b (id INTEGER);"))
                .containsExactly("CREATE TABLE a (id INTEGER)", "CREATE TABLE b (id INTEGER)");
        assertThat(SqlScriptSplitter.split("   -- only a comment\n")).isEmpty();
        assertThat(SqlScriptSplitter.split("")).isEmpty();
    }

    @Test
    void keepsSemicolonsInsideQuotedStringsAndIdentifiers() {
        List<String> statements = SqlScriptSplitter.split(
                "INSERT INTO t (a, b) VALUES ('x;y', 'it''s;fine');" + " CREATE TABLE \"weird;name\" (id INTEGER);");

        assertThat(statements)
                .containsExactly(
                        "INSERT INTO t (a, b) VALUES ('x;y', 'it''s;fine')",
                        "CREATE TABLE \"weird;name\" (id INTEGER)");
    }

    @Test
    void stripsLineAndNestedBlockComments() {
        String script = """
        -- leading comment; with semicolon
        CREATE TABLE a (
          id INTEGER /* inline; comment */
        );
        /* outer /* nested; */ still comment */
        CREATE TABLE b (id INTEGER);
        """;

        assertThat(SqlScriptSplitter.split(script))
                .containsExactly("CREATE TABLE a (\n  id INTEGER  \n)", "CREATE TABLE b (id INTEGER)");
    }

    @Test
    void preservesDollarQuotedBodies() {
        String script = """
        CREATE FUNCTION f() RETURNS void AS $$
        BEGIN
          PERFORM 1;
          PERFORM 2;
        END;
        $$ LANGUAGE plpgsql;
        CREATE TABLE t (id INTEGER);
        """;

        List<String> statements = SqlScriptSplitter.split(script);
        assertThat(statements).hasSize(2);
        assertThat(statements.get(0)).contains("PERFORM 1;", "PERFORM 2;").contains("$$");
        assertThat(statements.get(1)).isEqualTo("CREATE TABLE t (id INTEGER)");
    }

    @Test
    void rejectsUnterminatedConstructs() {
        assertThatThrownBy(() -> SqlScriptSplitter.split("SELECT 'unterminated"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("quoted string");
        assertThatThrownBy(() -> SqlScriptSplitter.split("SELECT 1 /* unterminated"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("block comment");
        assertThatThrownBy(() -> SqlScriptSplitter.split("SELECT $$unterminated"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("dollar-quoted");
    }

    @Test
    void normalizesWindowsLineEndings() {
        assertThat(SqlScriptSplitter.split("CREATE TABLE a (\r\n id INTEGER\r\n);"))
                .containsExactly("CREATE TABLE a (\n id INTEGER\n)");
    }
}
