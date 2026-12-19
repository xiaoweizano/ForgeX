package dev.forgex.repository.settings;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.platform.DatabaseDialect;
import dev.forgex.core.platform.ports.PlatformSettingRepository;
import dev.forgex.repository.packages.JdbcTimestamps;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/** JDBC platform settings store over the {@code platform_setting} table (SQLite + PostgreSQL). */
@Component
public class JdbcPlatformSettingRepository implements PlatformSettingRepository {

    private final DataSource dataSource;
    private final DatabaseDialect dialect;
    private final Clock clock;

    public JdbcPlatformSettingRepository(DataSource dataSource, DatabaseDialect dialect, Clock clock) {
        this.dataSource = dataSource;
        this.dialect = dialect;
        this.clock = clock;
    }

    @Override
    public Map<String, String> findAll() {
        Map<String, String> settings = new LinkedHashMap<>();
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement("SELECT setting_key, setting_value FROM platform_setting");
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                settings.put(resultSet.getString("setting_key"), resultSet.getString("setting_value"));
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Platform settings read failed.", e);
        }
        return settings;
    }

    @Override
    public void put(String key, String value) {
        try (Connection connection = dataSource.getConnection()) {
            int updated;
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE platform_setting SET setting_value = ?, updated_at = ? WHERE setting_key = ?")) {
                statement.setString(1, value);
                JdbcTimestamps.set(statement, 2, clock.instant(), dialect);
                statement.setString(3, key);
                updated = statement.executeUpdate();
            }
            if (updated == 0) {
                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO platform_setting (setting_key, setting_value, updated_at) VALUES (?, ?, ?)")) {
                    statement.setString(1, key);
                    statement.setString(2, value);
                    JdbcTimestamps.set(statement, 3, clock.instant(), dialect);
                    statement.executeUpdate();
                }
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Platform settings write failed.", e);
        }
    }

    @Override
    public void delete(String key) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement =
                        connection.prepareStatement("DELETE FROM platform_setting WHERE setting_key = ?")) {
            statement.setString(1, key);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Platform settings delete failed.", e);
        }
    }
}
