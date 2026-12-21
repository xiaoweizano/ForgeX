package dev.forgex.repository.packages;

import dev.forgex.core.packages.LifecycleStatus;
import dev.forgex.core.packages.TemplatePackageRecord;
import dev.forgex.core.packages.TrustLevel;
import dev.forgex.core.packages.ValidationStatus;
import dev.forgex.core.packages.ports.TemplatePackageRepository;
import dev.forgex.core.platform.DatabaseDialect;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/** JDBC template package repository for SQLite and PostgreSQL. */
@Component
public class JdbcTemplatePackageRepository extends JdbcPackageRepository<TemplatePackageRecord>
        implements TemplatePackageRepository {

    public JdbcTemplatePackageRepository(DataSource dataSource, DatabaseDialect dialect) {
        super(dataSource, dialect);
    }

    @Override
    protected String table() {
        return "template_package";
    }

    @Override
    protected String typeColumn() {
        return "project_kind";
    }

    @Override
    protected String capabilityColumn() {
        return "capabilities_json";
    }

    @Override
    protected String insertSql() {
        return """
        INSERT INTO template_package (
          instance_id, package_id, version, schema_version, name, description, license, project_kind,
          manifest_json, manifest_sha256, archive_storage_key, archive_sha256, archive_size_bytes,
          archive_entry_count, validation_status, validation_report_json, lifecycle_status,
          trust_level, minimum_forgex_version, installed_by, visibility, capabilities_json, tombstoned,
          created_at, updated_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """;
    }

    @Override
    protected void bindInsert(PreparedStatement statement, TemplatePackageRecord record) throws SQLException {
        statement.setString(1, record.instanceId());
        statement.setString(2, record.packageId());
        statement.setString(3, record.version());
        statement.setString(4, record.schemaVersion());
        statement.setString(5, record.name());
        statement.setString(6, record.description());
        statement.setString(7, record.license());
        statement.setString(8, record.projectKind());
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
    protected TemplatePackageRecord mapRow(ResultSet resultSet) throws SQLException {
        return new TemplatePackageRecord(
                resultSet.getString("instance_id"),
                resultSet.getString("package_id"),
                resultSet.getString("version"),
                resultSet.getString("schema_version"),
                resultSet.getString("name"),
                resultSet.getString("description"),
                resultSet.getString("license"),
                resultSet.getString("project_kind"),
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
