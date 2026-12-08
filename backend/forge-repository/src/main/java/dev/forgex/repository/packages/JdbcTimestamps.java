package dev.forgex.repository.packages;

import dev.forgex.core.platform.DatabaseDialect;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/** Maps UTC {@link Instant} values to dialect-specific JDBC representations. */
public final class JdbcTimestamps {

    private JdbcTimestamps() {}

    public static void set(PreparedStatement statement, int index, Instant instant, DatabaseDialect dialect)
            throws SQLException {
        if (dialect == DatabaseDialect.SQLITE) {
            statement.setString(index, instant.toString());
        } else {
            statement.setObject(index, OffsetDateTime.ofInstant(instant, ZoneOffset.UTC));
        }
    }

    public static Instant get(ResultSet resultSet, String column, DatabaseDialect dialect) throws SQLException {
        Object value = resultSet.getObject(column);
        if (value == null) {
            return null;
        }
        if (value instanceof OffsetDateTime offsetDateTime) {
            return offsetDateTime.toInstant();
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toInstant();
        }
        if (value instanceof String text) {
            return Instant.parse(text);
        }
        throw new SQLException("Unsupported timestamp value for column " + column);
    }

    public static String falseLiteral(DatabaseDialect dialect) {
        return dialect == DatabaseDialect.SQLITE ? "0" : "FALSE";
    }
}
