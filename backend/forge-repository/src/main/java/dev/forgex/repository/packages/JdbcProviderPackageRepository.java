package dev.forgex.repository.packages;

import dev.forgex.core.packages.LifecycleStatus;
import dev.forgex.core.packages.ProviderPackageRecord;
import dev.forgex.core.packages.TrustLevel;
import dev.forgex.core.packages.ValidationStatus;
import dev.forgex.core.packages.ports.ProviderPackageRepository;
import dev.forgex.core.platform.DatabaseDialect;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/** JDBC provider package repository for SQLite and PostgreSQL. */
@Component
public class JdbcProviderPackageRepository extends JdbcPackageRepository<ProviderPackageRecord>
        implements ProviderPackageRepository {

    public JdbcProviderPackageRepository(DataSource dataSource, DatabaseDialect dialect) {
        super(dataSource, dialect);
    }

    @Override
    public java.util.List<ProviderPackageRecord> listEnabledByCapability(String capabilityId) {
        String sql = "SELECT " + columns() + " FROM " + table()
                + " WHERE tombstoned = " + JdbcTimestamps.falseLiteral(dialect)
                + " AND lifecycle_status = 'ENABLED'"
                + " AND validation_status = 'VALID'"
                + " AND capabilities_json LIKE ? ESCAPE '\\'";
        try (java.sql.Connection connection = dataSource.getConnection();
                java.sql.PreparedStatement statement = connection.prepareStatement(sql)) {
            // capabilities_json is stored canonicalized; %22 quoting ensures the escaped-LIKE filter
            // cannot match a capability id that merely contains this one.
            statement.setString(1, JdbcPackageRepository.Like.containsRaw("%22" + capabilityId + "%22"));
            try (java.sql.ResultSet resultSet = statement.executeQuery()) {
                java.util.List<ProviderPackageRecord> records = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    records.add(mapRow(resultSet));
                }
                return records;
            }
        } catch (SQLException e) {
            throw new dev.forgex.common.error.ForgeXException(
                    dev.forgex.common.error.ApiErrorCode.DATABASE_UNAVAILABLE, "Capability provider query failed.", e);
        }
    }

    @Override
    protected String table() {
        return "provider_package";
    }

    @Override
    protected String typeColumn() {
        return "category";
    }

    @Override
    protected String capabilityColumn() {
        return "capabilities_json";
    }

    @Override
    protected String insertSql() {
        return """
        INSERT INTO provider_package (
          instance_id, package_id, version, schema_version, name, description, license, category,
          manifest_json, manifest_sha256, archive_storage_key, archive_sha256, archive_size_bytes,
          archive_entry_count, validation_status, validation_report_json, lifecycle_status,
          trust_level, minimum_forgex_version, installed_by, visibility, capabilities_json, tombstoned,
          created_at, updated_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """;
    }

    @Override
    protected void bindInsert(PreparedStatement statement, ProviderPackageRecord record) throws SQLException {
        statement.setString(1, record.instanceId());
        statement.setString(2, record.packageId());
        statement.setString(3, record.version());
        statement.setString(4, record.schemaVersion());
        statement.setString(5, record.name());
        statement.setString(6, record.description());
        statement.setString(7, record.license());
        statement.setString(8, record.category());
        statement.setString(9, record.manifestJson());
        statement.setString(10, record.manifestSha256());
        statement.setString(11, record.archiveStorageKey());
        statement.setString(12, record.archiveSha256());
        statement.setLong(13, record.archiveSizeBytes());
        statement.setInt(14, record.archiveEntryCount());
        statement.setString(15, record.validationStatus().name());
        statement.setString(16, record.validationReportJson());
        statement.setString(17, record.lifecycleStatus().name());
        statement.setString(18, record.trustLevel().name());
        statement.setString(19, record.minimumForgeXVersion());
        statement.setString(20, record.installedBy());
        statement.setString(21, record.visibility().name());
        statement.setString(22, record.capabilitiesJson());
        statement.setBoolean(23, record.tombstoned());
        JdbcTimestamps.set(statement, 24, record.createdAt(), dialect);
        JdbcTimestamps.set(statement, 25, record.updatedAt(), dialect);
    }

    @Override
    protected ProviderPackageRecord mapRow(ResultSet resultSet) throws SQLException {
        return new ProviderPackageRecord(
                resultSet.getString("instance_id"),
                resultSet.getString("package_id"),
                resultSet.getString("version"),
                resultSet.getString("schema_version"),
                resultSet.getString("name"),
                resultSet.getString("description"),
                resultSet.getString("license"),
                resultSet.getString("category"),
                resultSet.getString("manifest_json"),
                resultSet.getString("manifest_sha256"),
                resultSet.getString("archive_storage_key"),
                resultSet.getString("archive_sha256"),
                resultSet.getLong("archive_size_bytes"),
                resultSet.getInt("archive_entry_count"),
                ValidationStatus.valueOf(resultSet.getString("validation_status")),
                resultSet.getString("validation_report_json"),
                LifecycleStatus.valueOf(resultSet.getString("lifecycle_status")),
                TrustLevel.valueOf(resultSet.getString("trust_level")),
                resultSet.getString("minimum_forgex_version"),
                resultSet.getString("installed_by"),
                dev.forgex.core.packages.PackageVisibility.valueOf(resultSet.getString("visibility")),
                resultSet.getString("capabilities_json"),
                resultSet.getBoolean("tombstoned"),
                instant(resultSet, "created_at"),
                instant(resultSet, "updated_at"));
    }

    private Instant instant(ResultSet resultSet, String column) throws SQLException {
        return JdbcTimestamps.get(resultSet, column, dialect);
    }
}
