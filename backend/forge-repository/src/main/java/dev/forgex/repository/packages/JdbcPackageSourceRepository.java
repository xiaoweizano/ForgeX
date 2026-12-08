package dev.forgex.repository.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.PackageSourceRow;
import dev.forgex.core.packages.PackageSourceType;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.ports.PackageSourceRepository;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/** JDBC package provenance repository. */
@Component
public class JdbcPackageSourceRepository implements PackageSourceRepository {

    private final DataSource dataSource;

    public JdbcPackageSourceRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void insert(PackageSourceRow row) {
        try (Connection connection = dataSource.getConnection()) {
            PackageJdbcSupport.insertSource(connection, row);
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Package source write failed.", e);
        }
    }

    @Override
    public Optional<PackageSourceRow> findByInstance(String instanceId) {
        String sql = "SELECT id, instance_id, package_type, source_type, source_uri, source_revision,"
                + " original_filename, created_at FROM package_source WHERE instance_id = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, instanceId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                return Optional.of(new PackageSourceRow(
                        resultSet.getString("id"),
                        resultSet.getString("instance_id"),
                        PackageType.parse(resultSet.getString("package_type")),
                        PackageSourceType.valueOf(resultSet.getString("source_type")),
                        resultSet.getString("source_uri"),
                        resultSet.getString("source_revision"),
                        resultSet.getString("original_filename"),
                        Instant.parse(resultSet.getString("created_at"))));
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Package source query failed.", e);
        }
    }
}
