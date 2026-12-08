package dev.forgex.repository.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.packages.PackageSourceRow;
import dev.forgex.core.packages.ProviderInstallation;
import dev.forgex.core.packages.TemplateInstallation;
import dev.forgex.core.packages.ports.PackageInstallationPort;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.core.validator.PackageFileEntry;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/**
 * Transactional installation of one package version: package row, per-file inventory, provenance
 * and audit event commit together or not at all.
 */
@Component
public class JdbcPackageInstallation implements PackageInstallationPort {

    private final DataSource dataSource;
    private final DatabaseDialect dialect;

    public JdbcPackageInstallation(DataSource dataSource, DatabaseDialect dialect) {
        this.dataSource = dataSource;
        this.dialect = dialect;
    }

    @Override
    public void install(
            ProviderInstallation installation,
            List<PackageFileEntry> files,
            PackageSourceRow source,
            AuditEvent audit) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                PackageJdbcSupport.insertProvider(connection, installation, dialect);
                PackageJdbcSupport.insertFiles(connection, installation.instanceId(), source.packageType(), files);
                PackageJdbcSupport.insertSource(connection, source);
                PackageJdbcSupport.insertAudit(connection, audit);
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Package installation failed.", e);
        }
    }

    @Override
    public void install(
            TemplateInstallation installation,
            List<PackageFileEntry> files,
            PackageSourceRow source,
            AuditEvent audit) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                PackageJdbcSupport.insertTemplate(connection, installation, dialect);
                PackageJdbcSupport.insertFiles(connection, installation.instanceId(), source.packageType(), files);
                PackageJdbcSupport.insertSource(connection, source);
                PackageJdbcSupport.insertAudit(connection, audit);
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Package installation failed.", e);
        }
    }
}
