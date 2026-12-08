package dev.forgex.repository.catalog;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.catalog.CapabilityDefinition;
import dev.forgex.core.catalog.ports.CapabilityDefinitionRepository;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/** JDBC capability definition repository for SQLite and PostgreSQL. */
@Component
public class JdbcCapabilityDefinitionRepository implements CapabilityDefinitionRepository {

    private final DataSource dataSource;

    public JdbcCapabilityDefinitionRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public boolean insertIfAbsent(CapabilityDefinition definition) {
        String sql = "INSERT INTO capability_definition (id, catalog_version, name, description, domain,"
                + " status, satisfaction, single_primary, allow_supporting, definition_json,"
                + " created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                + " ON CONFLICT DO NOTHING";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, definition.id());
            statement.setString(2, definition.catalogVersion());
            statement.setString(3, definition.name());
            statement.setString(4, definition.description());
            statement.setString(5, definition.domain());
            statement.setString(6, definition.status());
            statement.setString(7, definition.satisfaction());
            statement.setBoolean(8, definition.singlePrimary());
            statement.setBoolean(9, definition.allowSupporting());
            statement.setString(10, dev.forgex.core.packages.Json.toJson(definition));
            statement.setString(11, java.time.Instant.now().toString());
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            // SQLite (xerial) does not implement ON CONFLICT DO NOTHING without a conflict target
            // on all versions; fall back to existence check for dialect portability.
            if (findByKey(definition.id(), definition.catalogVersion()).isPresent()) {
                return false;
            }
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Capability seed failed.", e);
        }
    }

    @Override
    public List<CapabilityDefinition> findAll() {
        String sql = "SELECT definition_json FROM capability_definition ORDER BY id ASC";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet resultSet = statement.executeQuery()) {
            List<CapabilityDefinition> definitions = new ArrayList<>();
            while (resultSet.next()) {
                definitions.add(dev.forgex.core.packages.Json.convert(
                        dev.forgex.core.packages.Json.parseJson(resultSet.getString(1)), CapabilityDefinition.class));
            }
            return definitions;
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Capability query failed.", e);
        }
    }

    @Override
    public Optional<CapabilityDefinition> findById(String id) {
        String sql = "SELECT definition_json FROM capability_definition WHERE id = ?"
                + " ORDER BY catalog_version DESC LIMIT 1";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                return Optional.of(dev.forgex.core.packages.Json.convert(
                        dev.forgex.core.packages.Json.parseJson(resultSet.getString(1)), CapabilityDefinition.class));
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Capability query failed.", e);
        }
    }

    private Optional<CapabilityDefinition> findByKey(String id, String catalogVersion) {
        String sql = "SELECT definition_json FROM capability_definition WHERE id = ? AND catalog_version = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            statement.setString(2, catalogVersion);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                return Optional.of(dev.forgex.core.packages.Json.convert(
                        dev.forgex.core.packages.Json.parseJson(resultSet.getString(1)), CapabilityDefinition.class));
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Capability query failed.", e);
        }
    }
}
