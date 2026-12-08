package dev.forgex.repository.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.ports.PackageFileRepository;
import dev.forgex.core.validator.PackageFileEntry;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/** JDBC package file inventory repository. */
@Component
public class JdbcPackageFileRepository implements PackageFileRepository {

    private final DataSource dataSource;

    public JdbcPackageFileRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void replaceForInstance(String instanceId, PackageType type, List<PackageFileEntry> files) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                PackageJdbcSupport.insertFiles(connection, instanceId, type, files);
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Package file write failed.", e);
        }
    }

    @Override
    public List<PackageFileEntry> findByInstance(String instanceId) {
        String sql = "SELECT path, sha256, size_bytes FROM package_file WHERE instance_id = ? ORDER BY path ASC";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, instanceId);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<PackageFileEntry> files = new ArrayList<>();
                while (resultSet.next()) {
                    files.add(new PackageFileEntry(
                            resultSet.getString("path"),
                            resultSet.getString("sha256"),
                            resultSet.getLong("size_bytes")));
                }
                return files;
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Package file query failed.", e);
        }
    }
}
