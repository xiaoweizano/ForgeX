package dev.forgex.repository.users;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.core.users.AppUser;
import dev.forgex.core.users.UserRole;
import dev.forgex.core.users.UserStatus;
import dev.forgex.core.users.ports.UserRepository;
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

/** JDBC account repository for SQLite and PostgreSQL (ADR-026). */
@Component
public class JdbcUserRepository implements UserRepository {

    private static final String COLUMNS =
            "id, org_id, username, password_hash, display_name, user_role," + " status, created_at, updated_at";

    private final DataSource dataSource;
    private final DatabaseDialect dialect;

    public JdbcUserRepository(DataSource dataSource, DatabaseDialect dialect) {
        this.dataSource = dataSource;
        this.dialect = dialect;
    }

    @Override
    public Optional<AppUser> findByUsername(String username) {
        return query(
                "SELECT " + COLUMNS + " FROM app_user WHERE username = ?",
                statement -> statement.setString(1, username));
    }

    @Override
    public Optional<AppUser> findById(String id) {
        return query("SELECT " + COLUMNS + " FROM app_user WHERE id = ?", statement -> statement.setString(1, id));
    }

    @Override
    public List<AppUser> list() {
        List<AppUser> users = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement("SELECT " + COLUMNS + " FROM app_user ORDER BY username, id");
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                users.add(mapRow(resultSet));
            }
        } catch (SQLException e) {
            throw unavailable("User list failed.", e);
        }
        return users;
    }

    @Override
    public long count() {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM app_user");
                ResultSet resultSet = statement.executeQuery()) {
            resultSet.next();
            return resultSet.getLong(1);
        } catch (SQLException e) {
            throw unavailable("User count failed.", e);
        }
    }

    @Override
    public void insert(AppUser user) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO app_user (id, org_id, username, password_hash, display_name, user_role,"
                                + " status, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            statement.setString(1, user.id());
            statement.setString(2, user.orgId());
            statement.setString(3, user.username());
            statement.setString(4, user.passwordHash());
            setNullable(statement, 5, user.displayName());
            statement.setString(6, user.role().name());
            statement.setString(7, user.status().name());
            JdbcTimestamps.set(statement, 8, user.createdAt(), dialect);
            JdbcTimestamps.set(statement, 9, user.updatedAt(), dialect);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw unavailable("User insert failed.", e);
        }
    }

    @Override
    public void update(AppUser user) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "UPDATE app_user SET password_hash = ?, display_name = ?, user_role = ?, status = ?,"
                                + " updated_at = ? WHERE id = ?")) {
            statement.setString(1, user.passwordHash());
            setNullable(statement, 2, user.displayName());
            statement.setString(3, user.role().name());
            statement.setString(4, user.status().name());
            JdbcTimestamps.set(statement, 5, user.updatedAt(), dialect);
            statement.setString(6, user.id());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw unavailable("User update failed.", e);
        }
    }

    private Optional<AppUser> query(String sql, SqlBinder binder) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(mapRow(resultSet));
                }
                return Optional.empty();
            }
        } catch (SQLException e) {
            throw unavailable("User lookup failed.", e);
        }
    }

    private AppUser mapRow(ResultSet resultSet) throws SQLException {
        return new AppUser(
                resultSet.getString("id"),
                resultSet.getString("org_id"),
                resultSet.getString("username"),
                resultSet.getString("password_hash"),
                resultSet.getString("display_name"),
                UserRole.valueOf(resultSet.getString("user_role")),
                UserStatus.valueOf(resultSet.getString("status")),
                JdbcTimestamps.get(resultSet, "created_at", dialect),
                JdbcTimestamps.get(resultSet, "updated_at", dialect));
    }

    private static void setNullable(PreparedStatement statement, int index, String value) throws SQLException {
        if (value == null) {
            statement.setNull(index, java.sql.Types.VARCHAR);
        } else {
            statement.setString(index, value);
        }
    }

    private static ForgeXException unavailable(String message, SQLException cause) {
        return new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, message, cause);
    }

    @FunctionalInterface
    private interface SqlBinder {
        void bind(PreparedStatement statement) throws SQLException;
    }
}
