package dev.forgex.repository.profile;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.core.profile.ProjectProfile;
import dev.forgex.core.profile.ports.ProjectProfileRepository;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import dev.forgex.repository.packages.JdbcTimestamps;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/**
 * JDBC project profile repository for SQLite and PostgreSQL, over the {@code project_profile} table
 * from the initial schema. The {@code description} and {@code optimistic_version} columns are
 * reserved for V1.1 profile management and are not touched by V1 writes.
 */
@Component
public class JdbcProjectProfileRepository implements ProjectProfileRepository {

    private static final String COLUMNS = "id, name, spec_json, spec_sha256, created_at, updated_at, owner_id, shared";

    private static final String INSERT =
            "INSERT INTO project_profile (id, name, spec_json, spec_sha256, created_at, updated_at, owner_id,"
                    + " shared) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";

    private final DataSource dataSource;
    private final DatabaseDialect dialect;

    public JdbcProjectProfileRepository(DataSource dataSource, DatabaseDialect dialect) {
        this.dataSource = dataSource;
        this.dialect = dialect;
    }

    @Override
    public void insert(ProjectProfile profile) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setString(1, profile.id());
            statement.setString(2, profile.name());
            statement.setString(3, profile.specJson());
            statement.setString(4, profile.specSha256());
            JdbcTimestamps.set(statement, 5, profile.createdAt(), dialect);
            JdbcTimestamps.set(statement, 6, profile.updatedAt(), dialect);
            if (profile.ownerId() == null) {
                statement.setNull(7, java.sql.Types.VARCHAR);
            } else {
                statement.setString(7, profile.ownerId());
            }
            statement.setBoolean(8, profile.shared());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Project profile insert failed.", e);
        }
    }

    @Override
    public void update(ProjectProfile profile) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "UPDATE project_profile SET name = ?, spec_json = ?, spec_sha256 = ?, updated_at = ?,"
                                + " shared = ? WHERE id = ?")) {
            statement.setString(1, profile.name());
            statement.setString(2, profile.specJson());
            statement.setString(3, profile.specSha256());
            JdbcTimestamps.set(statement, 4, profile.updatedAt(), dialect);
            statement.setBoolean(5, profile.shared());
            statement.setString(6, profile.id());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Project profile update failed.", e);
        }
    }

    @Override
    public Optional<ProjectProfile> findById(String id) {
        return query(
                "SELECT " + COLUMNS + " FROM project_profile WHERE id = ?", statement -> statement.setString(1, id));
    }

    @Override
    public boolean existsByName(String name) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement("SELECT 1 FROM project_profile WHERE name = ?")) {
            statement.setString(1, name);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Project profile name check failed.", e);
        }
    }

    @Override
    public Page<ProjectProfile> list(PageRequest request) {
        return list(request, null);
    }

    @Override
    public Page<ProjectProfile> list(PageRequest request, String ownerId) {
        String where = ownerId == null ? "" : " WHERE owner_id = ?";
        long total;
        List<ProjectProfile> items = new ArrayList<>(request.size());
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement statement =
                    connection.prepareStatement("SELECT COUNT(*) FROM project_profile" + where)) {
                if (ownerId != null) {
                    statement.setString(1, ownerId);
                }
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    total = resultSet.getLong(1);
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("SELECT " + COLUMNS + " FROM project_profile"
                    + where + " ORDER BY updated_at DESC, id DESC LIMIT ? OFFSET ?")) {
                int index = 1;
                if (ownerId != null) {
                    statement.setString(index++, ownerId);
                }
                statement.setInt(index++, request.size());
                statement.setInt(index, request.offset());
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        items.add(mapRow(resultSet));
                    }
                }
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Project profile list failed.", e);
        }
        return Page.of(items, request, total);
    }

    @Override
    public boolean deleteById(String id) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement("DELETE FROM project_profile WHERE id = ?")) {
            statement.setString(1, id);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Project profile delete failed.", e);
        }
    }

    private interface SqlBinder {
        void bind(PreparedStatement statement) throws SQLException;
    }

    private Optional<ProjectProfile> query(String sql, SqlBinder binder) {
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
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Project profile query failed.", e);
        }
    }

    private ProjectProfile mapRow(ResultSet resultSet) throws SQLException {
        return new ProjectProfile(
                resultSet.getString("id"),
                resultSet.getString("name"),
                resultSet.getString("spec_json"),
                resultSet.getString("spec_sha256"),
                JdbcTimestamps.get(resultSet, "created_at", dialect),
                JdbcTimestamps.get(resultSet, "updated_at", dialect),
                resultSet.getString("owner_id"),
                resultSet.getBoolean("shared"));
    }

    /** Own profiles plus every shared profile (V2.0 sharing); {@code ownerId == null} → all. */
    @Override
    public Page<ProjectProfile> listVisible(PageRequest request, String ownerId) {
        String where = ownerId == null ? "" : " WHERE (owner_id = ? OR shared = " + trueLiteral() + ")";
        long total;
        List<ProjectProfile> items = new ArrayList<>(request.size());
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement statement =
                    connection.prepareStatement("SELECT COUNT(*) FROM project_profile" + where)) {
                if (ownerId != null) {
                    statement.setString(1, ownerId);
                }
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    total = resultSet.getLong(1);
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("SELECT " + COLUMNS + " FROM project_profile"
                    + where + " ORDER BY updated_at DESC, id DESC LIMIT ? OFFSET ?")) {
                int index = 1;
                if (ownerId != null) {
                    statement.setString(index++, ownerId);
                }
                statement.setInt(index++, request.size());
                statement.setInt(index, request.offset());
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        items.add(mapRow(resultSet));
                    }
                }
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Project profile list failed.", e);
        }
        return Page.of(items, request, total);
    }

    private String trueLiteral() {
        return dialect == DatabaseDialect.SQLITE ? "1" : "TRUE";
    }
}
