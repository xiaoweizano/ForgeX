package dev.forgex.repository.packages;

import dev.forgex.common.error.ApiErrorCode;
import dev.forgex.common.error.ForgeXException;
import dev.forgex.core.packages.CommunityReview;
import dev.forgex.core.packages.PackageType;
import dev.forgex.core.packages.ports.CommunityReviewRepository;
import dev.forgex.core.packages.ports.CommunityReviewRepository.RatingStats;
import dev.forgex.core.platform.DatabaseDialect;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

/** JDBC persistence for community package reviews (V2.2, ADR-042). */
@Component
public class JdbcCommunityReviewRepository implements CommunityReviewRepository {

    private static final String COLUMNS =
            "id, package_type, package_id, author, rating, comment, created_at, updated_at";

    private final DataSource dataSource;
    private final DatabaseDialect dialect;

    public JdbcCommunityReviewRepository(DataSource dataSource, DatabaseDialect dialect) {
        this.dataSource = dataSource;
        this.dialect = dialect;
    }

    @Override
    public void upsert(CommunityReview review) {
        String sql = "INSERT INTO package_reviews (" + COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
                + " ON CONFLICT (package_type, package_id, author) DO UPDATE SET"
                + " id = excluded.id, rating = excluded.rating, comment = excluded.comment,"
                + " created_at = excluded.created_at, updated_at = excluded.updated_at";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, review.id());
            statement.setString(2, review.packageType().name());
            statement.setString(3, review.packageId());
            statement.setString(4, review.author());
            statement.setInt(5, review.rating());
            statement.setString(6, review.comment());
            JdbcTimestamps.set(statement, 7, review.createdAt(), dialect);
            JdbcTimestamps.set(statement, 8, review.updatedAt(), dialect);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Review write failed.", e);
        }
    }

    @Override
    public Optional<CommunityReview> find(PackageType type, String packageId, String author) {
        String sql = "SELECT " + COLUMNS + " FROM package_reviews"
                + " WHERE package_type = ? AND package_id = ? AND author = ?";
        return queryOne(sql, type.name(), packageId, author);
    }

    @Override
    public Optional<CommunityReview> findById(String reviewId) {
        return queryOne("SELECT " + COLUMNS + " FROM package_reviews WHERE id = ?", reviewId);
    }

    @Override
    public List<CommunityReview> listByPackage(PackageType type, String packageId) {
        String sql = "SELECT " + COLUMNS + " FROM package_reviews"
                + " WHERE package_type = ? AND package_id = ? ORDER BY updated_at DESC, id DESC";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, type.name());
            statement.setString(2, packageId);
            return mapAll(statement);
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Review query failed.", e);
        }
    }

    @Override
    public boolean deleteById(String reviewId) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement("DELETE FROM package_reviews WHERE id = ?")) {
            statement.setString(1, reviewId);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Review delete failed.", e);
        }
    }

    @Override
    public Map<String, RatingStats> stats(PackageType type) {
        String sql = "SELECT package_id, COUNT(*), AVG(rating) FROM package_reviews"
                + " WHERE package_type = ? GROUP BY package_id";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, type.name());
            Map<String, RatingStats> result = new HashMap<>();
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    result.put(resultSet.getString(1), new RatingStats(resultSet.getLong(2), resultSet.getDouble(3)));
                }
            }
            return Map.copyOf(result);
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Review stats query failed.", e);
        }
    }

    @Override
    public RatingStats statsFor(PackageType type, String packageId) {
        String sql = "SELECT COUNT(*), AVG(rating) FROM package_reviews" + " WHERE package_type = ? AND package_id = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, type.name());
            statement.setString(2, packageId);
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return new RatingStats(resultSet.getLong(1), resultSet.getDouble(2));
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Review stats query failed.", e);
        }
    }

    private Optional<CommunityReview> queryOne(String sql, Object... params) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                statement.setObject(i + 1, params[i]);
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(mapRow(resultSet)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new ForgeXException(ApiErrorCode.DATABASE_UNAVAILABLE, "Review query failed.", e);
        }
    }

    private List<CommunityReview> mapAll(PreparedStatement statement) throws SQLException {
        try (ResultSet resultSet = statement.executeQuery()) {
            List<CommunityReview> reviews = new ArrayList<>();
            while (resultSet.next()) {
                reviews.add(mapRow(resultSet));
            }
            return List.copyOf(reviews);
        }
    }

    private CommunityReview mapRow(ResultSet resultSet) throws SQLException {
        return new CommunityReview(
                resultSet.getString("id"),
                PackageType.valueOf(resultSet.getString("package_type")),
                resultSet.getString("package_id"),
                resultSet.getString("author"),
                resultSet.getInt("rating"),
                resultSet.getString("comment"),
                JdbcTimestamps.get(resultSet, "created_at", dialect),
                JdbcTimestamps.get(resultSet, "updated_at", dialect));
    }
}
