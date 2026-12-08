package dev.forgex.core.packages.ports;

import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.packages.PackageSourceRow;
import dev.forgex.core.packages.ProviderInstallation;
import dev.forgex.core.packages.TemplateInstallation;
import dev.forgex.core.validator.PackageFileEntry;
import java.util.List;

/**
 * Transactional installation port: package row, file inventory, provenance and the audit event are
 * persisted atomically or not at all.
 */
public interface PackageInstallationPort {

    void install(
            ProviderInstallation installation, List<PackageFileEntry> files, PackageSourceRow source, AuditEvent audit);

    void install(
            TemplateInstallation installation, List<PackageFileEntry> files, PackageSourceRow source, AuditEvent audit);
}
