package dev.forgex.repository.build;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.build.BuildVerificationRecord;
import dev.forgex.core.build.BuildVerificationStatus;
import dev.forgex.core.build.ports.BuildVerificationRepository;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.repository.packages.JdbcTimestamps;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/** JDBC build verification repository for SQLite and PostgreSQL. */
@Component
public class JdbcBuildVerificationRepository implements BuildVerificationRepository {

    private static final String INSERT =
            "INSERT INTO build_verification (id, job_id, status, command_profile, exit_code, duration_ms,"
                    + " log_storage_key, started_at, finished_at, created_at)"
                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private static final String UPDATE =
            "UPDATE build_verification SET status = ?, exit_code = ?, duration_ms = ?, log_storage_key = ?,"
                    + " started_at = ?, finished_at = ? WHERE id = ?";

    private static final String SELECT_LATEST =
            "SELECT id, job_id, status, command_profile, exit_code, duration_ms, log_storage_key,"
                    + " started_at, finished_at, created_at FROM build_verification WHERE job_id = ?"
                    + " ORDER BY created_at DESC, id DESC LIMIT 1";

    private final DataSource dataSource;
    private final DatabaseDialect dialect;

    public JdbcBuildVerificationRepository(DataSource dataSource, DatabaseDialect dialect) {
        this.dataSource = dataSource;
        this.dialect = dialect;
    }

    @Override
    public void insert(BuildVerificationRecord record) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setString(1, record.id());
            statement.setString(2, record.jobId());
            statement.setString(3, record.status().name());
            statement.setString(4, record.commandProfile());
            setNullableInt(statement, 5, record.exitCode());
            setNullableLong(statement, 6, record.durationMs());
            setNullableString(statement, 7, record.logStorageKey());
            setNullableInstant(statement, 8, record.startedAt());
            setNullableInstant(statement, 9, record.finishedAt());
            JdbcTimestamps.set(statement, 10, record.createdAt(), dialect);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Build verification insert failed.", e);
        }
    }

    @Override
    public void update(BuildVerificationRecord record) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(UPDATE)) {
            statement.setString(1, record.status().name());
            setNullableInt(statement, 2, record.exitCode());
            setNullableLong(statement, 3, record.durationMs());
            setNullableString(statement, 4, record.logStorageKey());
            setNullableInstant(statement, 5, record.startedAt());
            setNullableInstant(statement, 6, record.finishedAt());
            statement.setString(7, record.id());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Build verification update failed.", e);
        }
    }

    @Override
    public Optional<BuildVerificationRecord> findLatestByJob(String jobId) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_LATEST)) {
            statement.setString(1, jobId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                return Optional.of(new BuildVerificationRecord(
                        resultSet.getString("id"),
                        resultSet.getString("job_id"),
                        BuildVerificationStatus.valueOf(resultSet.getString("status")),
                        resultSet.getString("command_profile"),
                        (Integer) resultSet.getObject("exit_code"),
                        resultSet.getObject("duration_ms") == null
                                ? null
                                : ((Number) resultSet.getObject("duration_ms")).longValue(),
                        resultSet.getString("log_storage_key"),
                        JdbcTimestamps.get(resultSet, "started_at", dialect),
                        JdbcTimestamps.get(resultSet, "finished_at", dialect),
                        JdbcTimestamps.get(resultSet, "created_at", dialect)));
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Build verification query failed.", e);
        }
    }

    private void setNullableString(PreparedStatement statement, int index, String value) throws SQLException {
        if (value == null) {
            statement.setNull(index, java.sql.Types.VARCHAR);
        } else {
            statement.setString(index, value);
        }
    }

    private void setNullableInt(PreparedStatement statement, int index, Integer value) throws SQLException {
        if (value == null) {
            statement.setNull(index, java.sql.Types.INTEGER);
        } else {
            statement.setInt(index, value);
        }
    }

    private void setNullableLong(PreparedStatement statement, int index, Long value) throws SQLException {
        if (value == null) {
            statement.setNull(index, java.sql.Types.BIGINT);
        } else {
            statement.setLong(index, value);
        }
    }

    private void setNullableInstant(PreparedStatement statement, int index, Instant value) throws SQLException {
        if (value == null) {
            statement.setNull(index, java.sql.Types.TIMESTAMP);
        } else {
            JdbcTimestamps.set(statement, index, value, dialect);
        }
    }
}
