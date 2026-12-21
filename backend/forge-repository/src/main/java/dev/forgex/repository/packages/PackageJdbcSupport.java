package dev.forgex.repository.packages;

import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.packages.PackageSourceRow;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.ProviderInstallation;
import dev.forgex.core.packages.TemplateInstallation;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.core.validator.PackageFileEntry;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

/** Shared insert statements used by the transactional installation and standalone repositories. */
final class PackageJdbcSupport {

    private static final String INSERT_PROVIDER = """
      INSERT INTO provider_package (
        instance_id, package_id, version, schema_version, name, description, license, category,
        manifest_json, manifest_sha256, archive_storage_key, archive_sha256, archive_size_bytes,
        archive_entry_count, validation_status, validation_report_json, lifecycle_status,
        trust_level, minimum_forgex_version, installed_by, visibility, capabilities_json, tombstoned,
        created_at, updated_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      """;

    private static final String INSERT_TEMPLATE = """
      INSERT INTO template_package (
        instance_id, package_id, version, schema_version, name, description, license, project_kind,
        manifest_json, manifest_sha256, archive_storage_key, archive_sha256, archive_size_bytes,
        archive_entry_count, validation_status, validation_report_json, lifecycle_status,
        trust_level, minimum_forgex_version, installed_by, visibility, capabilities_json, tombstoned,
        created_at, updated_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      """;

    private PackageJdbcSupport() {}

    static void insertProvider(Connection connection, ProviderInstallation installation, DatabaseDialect dialect)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(INSERT_PROVIDER)) {
            statement.setString(1, installation.instanceId());
            statement.setString(2, installation.packageId());
            statement.setString(3, installation.version());
            statement.setString(4, installation.schemaVersion());
            statement.setString(5, installation.name());
            statement.setString(6, installation.description());
            statement.setString(7, installation.license());
            statement.setString(8, installation.category());
            statement.setString(9, installation.manifestJson());
            statement.setString(10, installation.manifestSha256());
            statement.setString(11, installation.archiveStorageKey());
            statement.setString(12, installation.archiveSha256());
            statement.setLong(13, installation.archiveSizeBytes());
            statement.setInt(14, installation.archiveEntryCount());
            statement.setString(15, installation.validationStatus().name());
            statement.setString(16, installation.validationReportJson());
            statement.setString(17, installation.lifecycleStatus().name());
            statement.setString(18, installation.trustLevel().name());
            statement.setString(19, installation.minimumForgeXVersion());
            statement.setString(20, installation.installedBy());
            statement.setString(21, installation.visibility().name());
            statement.setString(22, installation.capabilitiesJson());
            statement.setBoolean(23, false);
            JdbcTimestamps.set(statement, 24, installation.timestamp(), dialect);
            JdbcTimestamps.set(statement, 25, installation.timestamp(), dialect);
            statement.executeUpdate();
        }
    }

    static void insertTemplate(Connection connection, TemplateInstallation installation, DatabaseDialect dialect)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(INSERT_TEMPLATE)) {
            statement.setString(1, installation.instanceId());
            statement.setString(2, installation.packageId());
            statement.setString(3, installation.version());
            statement.setString(4, installation.schemaVersion());
            statement.setString(5, installation.name());
            statement.setString(6, installation.description());
            statement.setString(7, installation.license());
            statement.setString(8, installation.projectKind());
            statement.setString(9, installation.manifestJson());
            statement.setString(10, installation.manifestSha256());
            statement.setString(11, installation.archiveStorageKey());
            statement.setString(12, installation.archiveSha256());
            statement.setLong(13, installation.archiveSizeBytes());
            statement.setInt(14, installation.archiveEntryCount());
            statement.setString(15, installation.validationStatus().name());
            statement.setString(16, installation.validationReportJson());
            statement.setString(17, installation.lifecycleStatus().name());
            statement.setString(18, installation.trustLevel().name());
            statement.setString(19, installation.minimumForgeXVersion());
            statement.setString(20, installation.installedBy());
            statement.setString(21, installation.visibility().name());
            statement.setString(22, installation.capabilitiesJson());
            statement.setBoolean(23, false);
            JdbcTimestamps.set(statement, 24, installation.timestamp(), dialect);
            JdbcTimestamps.set(statement, 25, installation.timestamp(), dialect);
            statement.executeUpdate();
        }
    }

    static void insertFiles(Connection connection, String instanceId, PackageType type, List<PackageFileEntry> files)
            throws SQLException {
        String sql = "INSERT INTO package_file (instance_id, package_type, path, sha256, size_bytes)"
                + " VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (PackageFileEntry file : files) {
                statement.setString(1, instanceId);
                statement.setString(2, type.apiName());
                statement.setString(3, file.path());
                statement.setString(4, file.sha256());
                statement.setLong(5, file.sizeBytes());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    static void insertSource(Connection connection, PackageSourceRow source) throws SQLException {
        String sql = "INSERT INTO package_source (id, instance_id, package_type, source_type, source_uri,"
                + " source_revision, original_filename, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, source.id());
            statement.setString(2, source.instanceId());
            statement.setString(3, source.packageType().apiName());
            statement.setString(4, source.sourceType().name());
            statement.setString(5, source.sourceUri());
            statement.setString(6, source.sourceRevision());
            statement.setString(7, source.originalFilename());
            statement.setString(8, source.createdAt().toString());
            statement.executeUpdate();
        }
    }

    static void insertAudit(Connection connection, AuditEvent event) throws SQLException {
        String sql = "INSERT INTO audit_event (id, event_type, actor, subject_type, subject_id, details_json,"
                + " trace_id, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, event.id());
            statement.setString(2, event.eventType());
            statement.setString(3, event.actor());
            statement.setString(4, event.subjectType());
            statement.setString(5, event.subjectId());
            statement.setString(6, event.detailsJson());
            statement.setString(7, event.traceId());
            statement.setString(8, event.occurredAt().toString());
            statement.executeUpdate();
        }
    }
}
