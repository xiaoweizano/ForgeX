package dev.forgex.repository.generation;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.generation.GeneratedArtifactRecord;
import dev.forgex.core.generation.ports.GeneratedArtifactRepository;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.repository.packages.JdbcTimestamps;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/** JDBC generated artifact repository for SQLite and PostgreSQL. */
@Component
public class JdbcGeneratedArtifactRepository implements GeneratedArtifactRepository {

    private static final String INSERT =
            "INSERT INTO generation_artifact (id, job_id, file_name, storage_key, sha256, size_bytes,"
                    + " expires_at, pinned, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private static final String SELECT =
            "SELECT id, job_id, file_name, storage_key, sha256, size_bytes, expires_at, pinned, created_at"
                    + " FROM generation_artifact WHERE job_id = ?"
                    + " ORDER BY created_at DESC, id DESC LIMIT 1";

    private static final String SELECT_EXPIRED =
            "SELECT id, job_id, file_name, storage_key, sha256, size_bytes, expires_at, pinned, created_at"
                    + " FROM generation_artifact WHERE expires_at < ?"
                    + " ORDER BY expires_at ASC, id ASC LIMIT ?";

    private final DataSource dataSource;
    private final DatabaseDialect dialect;

    public JdbcGeneratedArtifactRepository(DataSource dataSource, DatabaseDialect dialect) {
        this.dataSource = dataSource;
        this.dialect = dialect;
    }

    @Override
    public void insert(GeneratedArtifactRecord record) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setString(1, record.id());
            statement.setString(2, record.jobId());
            statement.setString(3, record.fileName());
            statement.setString(4, record.storageKey());
            statement.setString(5, record.sha256());
            statement.setLong(6, record.sizeBytes());
            JdbcTimestamps.set(statement, 7, record.expiresAt(), dialect);
            statement.setBoolean(8, record.pinned());
            JdbcTimestamps.set(statement, 9, record.createdAt(), dialect);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Artifact insert failed.", e);
        }
    }

    @Override
    public Optional<GeneratedArtifactRecord> findPrimaryByJob(String jobId) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT)) {
            statement.setString(1, jobId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                return Optional.of(mapRow(resultSet));
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Artifact query failed.", e);
        }
    }

    @Override
    public java.util.List<GeneratedArtifactRecord> findExpiredBefore(java.time.Instant cutoff, int limit) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_EXPIRED)) {
            JdbcTimestamps.set(statement, 1, cutoff, dialect);
            statement.setInt(2, limit);
            try (ResultSet resultSet = statement.executeQuery()) {
                java.util.List<GeneratedArtifactRecord> records = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    records.add(mapRow(resultSet));
                }
                return java.util.List.copyOf(records);
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Expired artifact query failed.", e);
        }
    }

    @Override
    public boolean deleteById(String id) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement("DELETE FROM generation_artifact WHERE id = ?")) {
            statement.setString(1, id);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Artifact delete failed.", e);
        }
    }

    private GeneratedArtifactRecord mapRow(ResultSet resultSet) throws SQLException {
        return new GeneratedArtifactRecord(
                resultSet.getString("id"),
                resultSet.getString("job_id"),
                resultSet.getString("file_name"),
                resultSet.getString("storage_key"),
                resultSet.getString("sha256"),
                resultSet.getLong("size_bytes"),
                JdbcTimestamps.get(resultSet, "expires_at", dialect),
                resultSet.getBoolean("pinned"),
                JdbcTimestamps.get(resultSet, "created_at", dialect));
    }
}
