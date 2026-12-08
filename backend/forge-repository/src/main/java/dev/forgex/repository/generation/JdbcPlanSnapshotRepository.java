package dev.forgex.repository.generation;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.generation.PlanSnapshotRecord;
import dev.forgex.core.generation.ports.PlanSnapshotRepository;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.repository.packages.JdbcTimestamps;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/** JDBC plan snapshot repository for SQLite and PostgreSQL. */
@Component
public class JdbcPlanSnapshotRepository implements PlanSnapshotRepository {

    private static final String INSERT =
            "INSERT INTO generation_plan_snapshot (id, job_id, plan_json, plan_sha256, generator_version,"
                    + " catalog_version, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)";

    private static final String SELECT =
            "SELECT id, job_id, plan_json, plan_sha256, generator_version, catalog_version, created_at"
                    + " FROM generation_plan_snapshot WHERE job_id = ?"
                    + " ORDER BY created_at DESC, id DESC LIMIT 1";

    private final DataSource dataSource;
    private final DatabaseDialect dialect;

    public JdbcPlanSnapshotRepository(DataSource dataSource, DatabaseDialect dialect) {
        this.dataSource = dataSource;
        this.dialect = dialect;
    }

    @Override
    public void insert(PlanSnapshotRecord record) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setString(1, record.id());
            statement.setString(2, record.jobId());
            statement.setString(3, record.planJson());
            statement.setString(4, record.planSha256());
            statement.setString(5, record.generatorVersion());
            statement.setString(6, record.catalogVersion());
            JdbcTimestamps.set(statement, 7, record.createdAt(), dialect);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Plan snapshot insert failed.", e);
        }
    }

    @Override
    public Optional<PlanSnapshotRecord> findByJobId(String jobId) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT)) {
            statement.setString(1, jobId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                return Optional.of(new PlanSnapshotRecord(
                        resultSet.getString("id"),
                        resultSet.getString("job_id"),
                        resultSet.getString("plan_json"),
                        resultSet.getString("plan_sha256"),
                        resultSet.getString("generator_version"),
                        resultSet.getString("catalog_version"),
                        JdbcTimestamps.get(resultSet, "created_at", dialect)));
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Plan snapshot query failed.", e);
        }
    }
}
