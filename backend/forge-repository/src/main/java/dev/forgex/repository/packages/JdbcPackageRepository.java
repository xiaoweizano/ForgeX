package dev.forgex.repository.packages;

import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.InstalledPackageRecord;
import dev.forgex.core.packages.LifecycleStatus;
import dev.forgex.core.packages.PackageVisibility;
import dev.forgex.core.packages.TrustLevel;
import dev.forgex.core.packages.ValidationStatus;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.core.shared.Page;
import dev.forgex.core.shared.PageRequest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;

/**
 * Shared JDBC implementation for package version repositories.
 *
 * <p>SQL stays vendor-neutral (LIMIT/OFFSET, LOWER/LIKE with an explicit escape); only timestamp
 * binding differs per dialect.
 */
abstract class JdbcPackageRepository<R extends InstalledPackageRecord> {

    final DataSource dataSource;
    final DatabaseDialect dialect;

    JdbcPackageRepository(DataSource dataSource, DatabaseDialect dialect) {
        this.dataSource = dataSource;
        this.dialect = dialect;
    }

    protected abstract String table();

    protected abstract String typeColumn();

    protected abstract String capabilityColumn();

    protected abstract String insertSql();

    protected abstract void bindInsert(PreparedStatement statement, R record) throws SQLException;

    protected abstract R mapRow(ResultSet resultSet) throws SQLException;

    protected String columns() {
        return "instance_id, package_id, version, schema_version, name, description, license, "
                + typeColumn()
                + ", manifest_json, manifest_sha256, archive_storage_key, archive_sha256,"
                + " archive_size_bytes, archive_entry_count, validation_status, validation_report_json,"
                + " lifecycle_status, trust_level, minimum_forgex_version, installed_by, visibility, capabilities_json,"
                + " tombstoned, created_at, updated_at";
    }

    public Optional<R> findByPackageIdAndVersion(String packageId, String version) {
        String sql = "SELECT " + columns() + " FROM " + table() + " WHERE package_id = ? AND version = ?";
        return queryOne(sql, packageId, version);
    }

    public Optional<R> findByInstanceId(String instanceId) {
        String sql = "SELECT " + columns() + " FROM " + table() + " WHERE instance_id = ?";
        return queryOne(sql, instanceId);
    }

    public Page<String> listPackageIds(
            PageRequest request, String typeFilter, String capabilityFilter, String q, boolean enabledOnly) {
        StringBuilder where = new StringBuilder("tombstoned = " + JdbcTimestamps.falseLiteral(dialect));
        List<Object> params = new ArrayList<>();
        if (enabledOnly) {
            where.append(" AND lifecycle_status = 'ENABLED'");
        }
        if (typeFilter != null && !typeFilter.isBlank()) {
            where.append(" AND ").append(typeColumn()).append(" = ?");
            params.add(typeFilter);
        }
        if (capabilityFilter != null && !capabilityFilter.isBlank()) {
            where.append(" AND ").append(capabilityColumn()).append(" LIKE ? ESCAPE '\\'");
            params.add(Like.escapeContains(capabilityFilter.toLowerCase(java.util.Locale.ROOT)));
        }
        if (q != null && !q.isBlank()) {
            String pattern = Like.escapeContains(q.toLowerCase(java.util.Locale.ROOT));
            where.append(" AND (LOWER(name) LIKE ? ESCAPE '\\' OR LOWER(description) LIKE ? ESCAPE '\\'"
                    + " OR LOWER(package_id) LIKE ? ESCAPE '\\')");
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
        }
        String whereClause = where.toString();
        String countSql = "SELECT COUNT(DISTINCT package_id) FROM " + table() + " WHERE " + whereClause;
        String listSql = "SELECT DISTINCT package_id FROM "
                + table()
                + " WHERE "
                + whereClause
                + " ORDER BY package_id ASC LIMIT ? OFFSET ?";

        long total;
        List<String> ids = new ArrayList<>(request.size());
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
                        ids.add(resultSet.getString(1));
                    }
                }
            }
        } catch (SQLException e) {
            throw new ForgeXException(
                    dev.forgex.common.error.ApiErrorCode.DATABASE_UNAVAILABLE, "Package catalog query failed.", e);
        }
        return Page.of(ids, request, total);
    }

    public List<R> listVersions(String packageId) {
        String sql = "SELECT "
                + columns()
                + " FROM "
                + table()
                + " WHERE package_id = ? AND tombstoned = "
                + JdbcTimestamps.falseLiteral(dialect)
                + " ORDER BY created_at DESC, instance_id DESC";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, packageId);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<R> records = new ArrayList<>();
                while (resultSet.next()) {
                    records.add(mapRow(resultSet));
                }
                return records;
            }
        } catch (SQLException e) {
            throw new ForgeXException(
                    dev.forgex.common.error.ApiErrorCode.DATABASE_UNAVAILABLE, "Package versions query failed.", e);
        }
    }

    public void updateLifecycle(String instanceId, LifecycleStatus status, TrustLevel trust, Instant at) {
        String sql = "UPDATE " + table() + " SET lifecycle_status = ?, trust_level = ?, updated_at = ?"
                + " WHERE instance_id = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status.name());
            statement.setString(2, trust.name());
            JdbcTimestamps.set(statement, 3, at, dialect);
            statement.setString(4, instanceId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(
                    dev.forgex.common.error.ApiErrorCode.DATABASE_UNAVAILABLE, "Package lifecycle update failed.", e);
        }
    }

    public void updateVisibility(String instanceId, PackageVisibility visibility, Instant at) {
        String sql = "UPDATE " + table() + " SET visibility = ?, updated_at = ? WHERE instance_id = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, visibility.name());
            JdbcTimestamps.set(statement, 2, at, dialect);
            statement.setString(3, instanceId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(
                    dev.forgex.common.error.ApiErrorCode.DATABASE_UNAVAILABLE, "Package visibility update failed.", e);
        }
    }

    /** All non-tombstoned versions imported by one account, newest first (private submissions). */
    public List<R> listByInstalledBy(String installedBy) {
        String sql = "SELECT "
                + columns()
                + " FROM "
                + table()
                + " WHERE installed_by = ? AND tombstoned = "
                + JdbcTimestamps.falseLiteral(dialect)
                + " ORDER BY created_at DESC, instance_id DESC";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, installedBy);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<R> records = new ArrayList<>();
                while (resultSet.next()) {
                    records.add(mapRow(resultSet));
                }
                return records;
            }
        } catch (SQLException e) {
            throw new ForgeXException(
                    dev.forgex.common.error.ApiErrorCode.DATABASE_UNAVAILABLE, "Package submissions query failed.", e);
        }
    }

    public int disableOthers(String packageId, String keepInstanceId, Instant at) {
        String sql = "UPDATE "
                + table()
                + " SET lifecycle_status = 'DISABLED', updated_at = ?"
                + " WHERE package_id = ? AND instance_id <> ? AND lifecycle_status = 'ENABLED'";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            JdbcTimestamps.set(statement, 1, at, dialect);
            statement.setString(2, packageId);
            statement.setString(3, keepInstanceId);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(
                    dev.forgex.common.error.ApiErrorCode.DATABASE_UNAVAILABLE,
                    "Package disable-others update failed.",
                    e);
        }
    }

    public void updateValidation(String instanceId, ValidationStatus status, String reportJson, Instant at) {
        String sql = "UPDATE " + table() + " SET validation_status = ?, validation_report_json = ?, updated_at = ?"
                + " WHERE instance_id = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status.name());
            statement.setString(2, reportJson);
            JdbcTimestamps.set(statement, 3, at, dialect);
            statement.setString(4, instanceId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(
                    dev.forgex.common.error.ApiErrorCode.DATABASE_UNAVAILABLE, "Package validation update failed.", e);
        }
    }

    public void tombstone(String instanceId, Instant at) {
        String sql = "UPDATE " + table() + " SET tombstoned = "
                + (dialect == DatabaseDialect.SQLITE ? "1" : "TRUE")
                + ", lifecycle_status = 'DISABLED', updated_at = ? WHERE instance_id = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            JdbcTimestamps.set(statement, 1, at, dialect);
            statement.setString(2, instanceId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(
                    dev.forgex.common.error.ApiErrorCode.DATABASE_UNAVAILABLE, "Package tombstone update failed.", e);
        }
    }

    void insert(R record) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(insertSql())) {
            bindInsert(statement, record);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(
                    dev.forgex.common.error.ApiErrorCode.DATABASE_UNAVAILABLE, "Package insert failed.", e);
        }
    }

    private Optional<R> queryOne(String sql, Object... params) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, List.of(params));
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(mapRow(resultSet));
                }
                return Optional.empty();
            }
        } catch (SQLException e) {
            throw new ForgeXException(
                    dev.forgex.common.error.ApiErrorCode.DATABASE_UNAVAILABLE, "Package query failed.", e);
        }
    }

    private static void bind(PreparedStatement statement, List<Object> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) {
            statement.setObject(i + 1, params.get(i));
        }
    }

    /** Escapes LIKE wildcards in user input and wraps it for contains-matching. */
    static final class Like {

        private Like() {}

        static String escapeContains(String value) {
            String escaped = value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
            return "%" + escaped + "%";
        }

        /** Wraps a platform-constructed pattern (no user input) for contains-matching. */
        static String containsRaw(String value) {
            return "%" + value + "%";
        }
    }
}
