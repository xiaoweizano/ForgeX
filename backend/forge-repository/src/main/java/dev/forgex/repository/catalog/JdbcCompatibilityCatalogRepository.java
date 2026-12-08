package dev.forgex.repository.catalog;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.catalog.ports.CompatibilityCatalogRepository;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/** JDBC compatibility catalog snapshot repository for SQLite and PostgreSQL. */
@Component
public class JdbcCompatibilityCatalogRepository implements CompatibilityCatalogRepository {

    private final DataSource dataSource;

    public JdbcCompatibilityCatalogRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public Optional<StoredCatalog> findActive() {
        return query(
                "SELECT version, content_json, sha256 FROM compatibility_catalog" + " WHERE status = 'ACTIVE'",
                null,
                true);
    }

    @Override
    public Optional<StoredCatalog> findByVersion(String version) {
        return query(
                "SELECT version, content_json, sha256 FROM compatibility_catalog WHERE version = ?", version, false);
    }

    @Override
    public boolean publish(String version, String contentJson, String sha256, long insertedAtEpochMillis) {
        if (findByVersion(version).isPresent()) {
            return false;
        }
        String currentlyActive = findActive().map(StoredCatalog::version).orElse(null);
        boolean activate = currentlyActive == null || currentlyActive.compareTo(version) < 0;
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                if (activate && currentlyActive != null) {
                    try (PreparedStatement deactivate = connection.prepareStatement(
                            "UPDATE compatibility_catalog SET status = 'ARCHIVED' WHERE status = 'ACTIVE'")) {
                        deactivate.executeUpdate();
                    }
                }
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO compatibility_catalog (version, content_json, sha256, status,"
                                + " imported_at) VALUES (?, ?, ?, ?, ?)")) {
                    insert.setString(1, version);
                    insert.setString(2, contentJson);
                    insert.setString(3, sha256);
                    insert.setString(4, activate ? "ACTIVE" : "ARCHIVED");
                    insert.setString(
                            5,
                            java.time.Instant.ofEpochMilli(insertedAtEpochMillis)
                                    .toString());
                    insert.executeUpdate();
                }
                connection.commit();
                return activate;
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            if (findByVersion(version).isPresent()) {
                return false;
            }
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Catalog publish failed.", e);
        }
    }

    private Optional<StoredCatalog> query(String sql, String versionParameter, boolean active) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            if (versionParameter != null) {
                statement.setString(1, versionParameter);
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                return Optional.of(new StoredCatalog(
                        resultSet.getString(1), resultSet.getString(2), resultSet.getString(3), active));
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Catalog query failed.", e);
        }
    }
}
