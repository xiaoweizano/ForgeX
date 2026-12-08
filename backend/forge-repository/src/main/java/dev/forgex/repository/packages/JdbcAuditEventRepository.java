package dev.forgex.repository.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.audit.AuditEvent;
import dev.forgex.core.audit.AuditEventRepository;
import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/** JDBC append-only audit event repository. */
@Component
public class JdbcAuditEventRepository implements AuditEventRepository {

    private final DataSource dataSource;

    public JdbcAuditEventRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void append(AuditEvent event) {
        try (Connection connection = dataSource.getConnection()) {
            PackageJdbcSupport.insertAudit(connection, event);
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Audit append failed.", e);
        }
    }
}
