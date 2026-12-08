package dev.forgex.repository.migration;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Splits a SQL script into executable statements.
 *
 * <p>Handles single-quoted and double-quoted strings, PostgreSQL dollar quoting, line comments and
 * (nested) block comments. Comments are removed from the emitted statements; strings are preserved.
 * Migrations must not rely on client-specific statement separators.
 */
public final class SqlScriptSplitter {

    private SqlScriptSplitter() {}

    public static List<String> split(String script) {
        Objects.requireNonNull(script, "script");
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int index = 0;
        int length = script.length();

        while (index < length) {
            char character = script.charAt(index);
            char next = index + 1 < length ? script.charAt(index + 1) : '\0';

            if (character == '-' && next == '-') {
                index += 2;
                while (index < length && script.charAt(index) != '\n') {
                    index++;
                }
                if (index < length) {
                    current.append('\n');
                    index++;
                }
                continue;
            }

            if (character == '/' && next == '*') {
                index = skipBlockComment(script, index);
                current.append(' ');
                continue;
            }

            if (character == '\'' || character == '"') {
                index = appendQuoted(script, index, current, character);
                continue;
            }

            if (character == '$') {
                int end = findDollarQuotedEnd(script, index);
                if (end >= 0) {
                    current.append(script, index, end);
                    index = end;
                    continue;
                }
            }

            if (character == ';') {
                appendStatement(statements, current);
                current.setLength(0);
                index++;
                continue;
            }

            current.append(character);
            index++;
        }

        appendStatement(statements, current);
        return List.copyOf(statements);
    }

    private static int skipBlockComment(String script, int start) {
        int index = start + 2;
        int depth = 1;
        while (index < script.length()) {
            if (script.charAt(index) == '/' && index + 1 < script.length() && script.charAt(index + 1) == '*') {
                depth++;
                index += 2;
            } else if (script.charAt(index) == '*' && index + 1 < script.length() && script.charAt(index + 1) == '/') {
                depth--;
                index += 2;
                if (depth == 0) {
                    return index;
                }
            } else {
                index++;
            }
        }
        throw new IllegalArgumentException("Unterminated block comment in SQL script");
    }

    private static int appendQuoted(String script, int start, StringBuilder target, char quote) {
        int index = start;
        target.append(quote);
        index++;
        while (index < script.length()) {
            char character = script.charAt(index);
            target.append(character);
            index++;
            if (character == quote) {
                if (index < script.length() && script.charAt(index) == quote) {
                    target.append(quote);
                    index++;
                } else {
                    return index;
                }
            }
        }
        throw new IllegalArgumentException("Unterminated quoted string in SQL script");
    }

    private static int findDollarQuotedEnd(String script, int start) {
        int index = start + 1;
        while (index < script.length()
                && (Character.isLetterOrDigit(script.charAt(index)) || script.charAt(index) == '_')) {
            if (index - start > 64) {
                return -1;
            }
            index++;
        }
        if (index >= script.length() || script.charAt(index) != '$') {
            return -1;
        }
        String delimiter = script.substring(start, index + 1);
        int close = script.indexOf(delimiter, index + 1);
        if (close < 0) {
            throw new IllegalArgumentException("Unterminated dollar-quoted string in SQL script");
        }
        return close + delimiter.length();
    }

    private static void appendStatement(List<String> statements, StringBuilder current) {
        String statement =
                current.toString().replace("\r\n", "\n").replace('\r', '\n').strip();
        if (!statement.isEmpty()) {
            statements.add(statement);
        }
    }
}
