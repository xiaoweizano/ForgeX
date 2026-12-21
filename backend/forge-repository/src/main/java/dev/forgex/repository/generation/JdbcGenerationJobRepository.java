package dev.forgex.repository.generation;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.generation.GenerationJobRecord;
import dev.forgex.core.generation.GenerationJobStatus;
import dev.forgex.core.generation.ports.GenerationJobRepository;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import dev.forgex.repository.packages.JdbcTimestamps;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/** JDBC generation job repository for SQLite and PostgreSQL. */
@Component
public class JdbcGenerationJobRepository implements GenerationJobRepository {

    private static final String COLUMNS =
            "id, status, template_id, template_version, project_group_id, project_artifact_id,"
                    + " spec_json, spec_sha256, plan_snapshot_id, client_request_id, error_code,"
                    + " error_message, diagnostics_json, report_storage_key, requested_by, created_at, updated_at";

    private static final String INSERT =
            "INSERT INTO generation_job (id, status, template_id, template_version, project_group_id,"
                    + " project_artifact_id, spec_json, spec_sha256, plan_snapshot_id, client_request_id,"
                    + " error_code, error_message, diagnostics_json, report_storage_key, requested_by,"
                    + " created_at, updated_at)"
                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private final DataSource dataSource;
    private final DatabaseDialect dialect;

    public JdbcGenerationJobRepository(DataSource dataSource, DatabaseDialect dialect) {
        this.dataSource = dataSource;
        this.dialect = dialect;
    }

    @Override
    public void insert(GenerationJobRecord record) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setString(1, record.id());
            statement.setString(2, record.status());
            statement.setString(3, record.templateId());
            statement.setString(4, record.templateVersion());
            statement.setString(5, record.projectGroupId());
            statement.setString(6, record.projectArtifactId());
            statement.setString(7, record.specJson());
            statement.setString(8, record.specSha256());
            setNullableString(statement, 9, record.planSnapshotId());
            setNullableString(statement, 10, record.clientRequestId());
            setNullableString(statement, 11, record.errorCode());
            setNullableString(statement, 12, record.errorMessage());
            setNullableString(statement, 13, record.diagnosticsJson());
            setNullableString(statement, 14, record.reportStorageKey());
            setNullableString(statement, 15, record.requestedBy());
            JdbcTimestamps.set(statement, 16, record.createdAt(), dialect);
            JdbcTimestamps.set(statement, 17, record.updatedAt(), dialect);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Generation job insert failed.", e);
        }
    }

    @Override
    public Optional<GenerationJobRecord> findById(String id) {
        return query(
                "SELECT " + COLUMNS + " FROM generation_job WHERE id = ?", statement -> statement.setString(1, id));
    }

    @Override
    public Optional<GenerationJobRecord> findByClientRequestId(String clientRequestId) {
        return query(
                "SELECT " + COLUMNS + " FROM generation_job WHERE client_request_id = ?",
                statement -> statement.setString(1, clientRequestId));
    }

    @Override
    public Page<GenerationJobRecord> list(PageRequest request, GenerationJobStatus status, String q, String actor) {
        StringBuilder where = new StringBuilder("1=1");
        List<Object> params = new ArrayList<>();
        if (status != null) {
            where.append(" AND status = ?");
            params.add(status.name());
        }
        if (actor != null && !actor.isBlank()) {
            where.append(" AND requested_by = ?");
            params.add(actor.strip());
        }
        if (q != null && !q.isBlank()) {
            // LOWER() keeps the filter case-insensitive on both SQLite and PostgreSQL.
            where.append(" AND (LOWER(project_artifact_id) LIKE LOWER(?) OR LOWER(project_group_id) LIKE LOWER(?)"
                    + " OR LOWER(template_id) LIKE LOWER(?) OR LOWER(client_request_id) LIKE LOWER(?))");
            String pattern = "%" + q.strip() + "%";
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
        }
        String countSql = "SELECT COUNT(*) FROM generation_job WHERE " + where;
        String listSql = "SELECT " + COLUMNS + " FROM generation_job WHERE " + where
                + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?";
        long total;
        List<GenerationJobRecord> items = new ArrayList<>(request.size());
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement statement = connection.prepareStatement(countSql)) {
                bind(statement, params);
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    total = resultSet.getLong(1);
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(listSql)) {
                List<Object> listParams = new ArrayList<>(params);
                listParams.add(request.size());
                listParams.add(request.offset());
                bind(statement, listParams);
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        items.add(mapRow(resultSet));
                    }
                }
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Generation job list failed.", e);
        }
        return Page.of(items, request, total);
    }

    @Override
    public void markStatus(String id, GenerationJobStatus status, Instant at) {
        update("UPDATE generation_job SET status = ?, updated_at = ? WHERE id = ?", statement -> {
            statement.setString(1, status.name());
            JdbcTimestamps.set(statement, 2, at, dialect);
            statement.setString(3, id);
        });
    }

    @Override
    public void linkTemplateVersion(String id, String version, Instant at) {
        update("UPDATE generation_job SET template_version = ?, updated_at = ? WHERE id = ?", statement -> {
            statement.setString(1, version);
            JdbcTimestamps.set(statement, 2, at, dialect);
            statement.setString(3, id);
        });
    }

    @Override
    public void markPlanned(String id, String planSnapshotId, Instant at) {
        update(
                "UPDATE generation_job SET status = 'PLANNED', plan_snapshot_id = ?, updated_at = ?" + " WHERE id = ?",
                statement -> {
                    statement.setString(1, planSnapshotId);
                    JdbcTimestamps.set(statement, 2, at, dialect);
                    statement.setString(3, id);
                });
    }

    @Override
    public void markCompleted(String id, String reportStorageKey, Instant at) {
        update(
                "UPDATE generation_job SET status = 'COMPLETED', report_storage_key = ?, updated_at = ?"
                        + " WHERE id = ?",
                statement -> {
                    statement.setString(1, reportStorageKey);
                    JdbcTimestamps.set(statement, 2, at, dialect);
                    statement.setString(3, id);
                });
    }

    @Override
    public void markBlocked(String id, String errorCode, String errorMessage, String diagnosticsJson, Instant at) {
        update(
                "UPDATE generation_job SET status = 'BLOCKED', error_code = ?, error_message = ?,"
                        + " diagnostics_json = ?, updated_at = ? WHERE id = ?",
                statement -> {
                    statement.setString(1, errorCode);
                    statement.setString(2, errorMessage);
                    statement.setString(3, diagnosticsJson);
                    JdbcTimestamps.set(statement, 4, at, dialect);
                    statement.setString(5, id);
                });
    }

    @Override
    public void markFailed(String id, String errorCode, String errorMessage, Instant at) {
        update(
                "UPDATE generation_job SET status = 'FAILED', error_code = ?, error_message = ?,"
                        + " updated_at = ? WHERE id = ?",
                statement -> {
                    statement.setString(1, errorCode);
                    statement.setString(2, errorMessage);
                    JdbcTimestamps.set(statement, 3, at, dialect);
                    statement.setString(4, id);
                });
    }

    private interface SqlBinder {
        void bind(PreparedStatement statement) throws SQLException;
    }

    private Optional<GenerationJobRecord> query(String sql, SqlBinder binder) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                return Optional.of(mapRow(resultSet));
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Generation job query failed.", e);
        }
    }

    private void update(String sql, SqlBinder binder) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Generation job update failed.", e);
        }
    }

    private static void setNullableString(PreparedStatement statement, int index, String value) throws SQLException {
        if (value == null) {
            statement.setNull(index, java.sql.Types.VARCHAR);
        } else {
            statement.setString(index, value);
        }
    }

    private static void bind(PreparedStatement statement, List<Object> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) {
            statement.setObject(i + 1, params.get(i));
        }
    }

    private GenerationJobRecord mapRow(ResultSet resultSet) throws SQLException {
        return new GenerationJobRecord(
                resultSet.getString("id"),
                resultSet.getString("status"),
                resultSet.getString("template_id"),
                resultSet.getString("template_version"),
                resultSet.getString("project_group_id"),
                resultSet.getString("project_artifact_id"),
                resultSet.getString("spec_json"),
                resultSet.getString("spec_sha256"),
                resultSet.getString("plan_snapshot_id"),
                resultSet.getString("client_request_id"),
                resultSet.getString("error_code"),
                resultSet.getString("error_message"),
                resultSet.getString("diagnostics_json"),
                resultSet.getString("report_storage_key"),
                resultSet.getString("requested_by"),
                JdbcTimestamps.get(resultSet, "created_at", dialect),
                JdbcTimestamps.get(resultSet, "updated_at", dialect));
    }
}
