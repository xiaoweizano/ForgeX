package dev.forgex.repository.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/** JDBC append-only audit event repository with a filtered read side (V2.0 audit log). */
@Component
public class JdbcAuditEventRepository implements AuditEventRepository {

    private static final String COLUMNS =
            "id, event_type, actor, subject_type, subject_id, details_json, trace_id, occurred_at";

    private final DataSource dataSource;
    private final DatabaseDialect dialect;

    public JdbcAuditEventRepository(DataSource dataSource, DatabaseDialect dialect) {
        this.dataSource = dataSource;
        this.dialect = dialect;
    }

    @Override
    public void append(AuditEvent event) {
        try (Connection connection = dataSource.getConnection()) {
            PackageJdbcSupport.insertAudit(connection, event);
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Audit append failed.", e);
        }
    }

    @Override
    public Page<AuditEvent> list(PageRequest request, String q, String eventType, String actor) {
        StringBuilder where = new StringBuilder("1=1");
        List<Object> params = new ArrayList<>();
        if (eventType != null && !eventType.isBlank()) {
            where.append(" AND event_type = ?");
            params.add(eventType.strip());
        }
        if (actor != null && !actor.isBlank()) {
            where.append(" AND actor = ?");
            params.add(actor.strip());
        }
        if (q != null && !q.isBlank()) {
            where.append(" AND (LOWER(event_type) LIKE LOWER(?) OR LOWER(actor) LIKE LOWER(?)"
                    + " OR LOWER(subject_id) LIKE LOWER(?) OR LOWER(trace_id) LIKE LOWER(?))");
            String pattern = "%" + q.strip() + "%";
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
        }
        long total;
        List<AuditEvent> items = new ArrayList<>(request.size());
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement statement =
                    connection.prepareStatement("SELECT COUNT(*) FROM audit_event WHERE " + where)) {
                bind(statement, params);
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    total = resultSet.getLong(1);
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("SELECT " + COLUMNS
                    + " FROM audit_event WHERE " + where + " ORDER BY occurred_at DESC, id DESC LIMIT ? OFFSET ?")) {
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
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Audit query failed.", e);
        }
        return Page.of(items, request, total);
    }

    @Override
    public int deleteOlderThan(java.time.Instant cutoff) {
        String sql = "DELETE FROM audit_event WHERE occurred_at < ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            JdbcTimestamps.set(statement, 1, cutoff, dialect);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Audit retention purge failed.", e);
        }
    }

    private AuditEvent mapRow(ResultSet resultSet) throws SQLException {
        return new AuditEvent(
                resultSet.getString("id"),
                resultSet.getString("event_type"),
                resultSet.getString("actor"),
                resultSet.getString("subject_type"),
                resultSet.getString("subject_id"),
                resultSet.getString("details_json"),
                resultSet.getString("trace_id"),
                JdbcTimestamps.get(resultSet, "occurred_at", dialect));
    }

    private static void bind(PreparedStatement statement, List<Object> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) {
            Object param = params.get(i);
            if (param instanceof Integer value) {
                statement.setInt(i + 1, value);
            } else {
                statement.setString(i + 1, param.toString());
            }
        }
    }
}
