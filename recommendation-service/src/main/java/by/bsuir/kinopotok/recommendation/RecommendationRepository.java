package by.bsuir.kinopotok.recommendation;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Repository
class RecommendationRepository {
    private static final String DATABASE = "recommendation";

    RecommendationRepository() {
        try (Connection connection = DatabaseSupport.open(DATABASE); Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS content_signals(content_id UUID PRIMARY KEY,base_score DOUBLE PRECISION NOT NULL,updated_at TIMESTAMP NOT NULL)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS user_signals(user_id UUID NOT NULL,content_id UUID NOT NULL,view_weight DOUBLE PRECISION NOT NULL,rating INTEGER,updated_at TIMESTAMP NOT NULL,PRIMARY KEY(user_id,content_id))");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS user_context(user_id UUID PRIMARY KEY,subscription_active BOOLEAN NOT NULL,plan_code VARCHAR(32),access_until TIMESTAMP,lifetime_value NUMERIC(12,2) NOT NULL,updated_at TIMESTAMP NOT NULL)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS recommendation_events(event_id UUID PRIMARY KEY,processed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP)");
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    boolean apply(DomainEvent event) {
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO recommendation_events(event_id) VALUES (?)")) {
                statement.setObject(1, event.eventId());
                statement.executeUpdate();
            } catch (SQLException exception) {
                if ("23505".equals(exception.getSQLState())) {
                    connection.rollback();
                    return false;
                }
                throw exception;
            }
            switch (event.type()) {
                case "CONTENT_PUBLISHED", "CONTENT_UPSERTED" -> upsertContent(connection, event.aggregateId());
                case "CONTENT_RATED" -> updateRating(connection, event);
                case "VIEWING_PROGRESS", "VIEWING_COMPLETED" -> updateViewing(connection, event);
                case "SUBSCRIPTION_ACTIVATED", "SUBSCRIPTION_RENEWED" -> updateSubscription(connection, event, true);
                case "SUBSCRIPTION_CANCELLED" -> updateSubscription(connection, event, false);
                case "PAYMENT_COMPLETED" -> updateLifetimeValue(connection, event);
                default -> { }
            }
            connection.commit();
            return true;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    List<Row> find(UUID userId, int limit) {
        List<Row> result = new ArrayList<>();
        try (Connection connection = DatabaseSupport.open(DATABASE);
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT c.content_id,
                            c.base_score
                              + COALESCE(a.community_rating,0)/10.0
                              + COALESCE(u.rating,0)/10.0
                              + COALESCE(u.view_weight,0)*0.2
                              + CASE WHEN ctx.subscription_active=TRUE AND (ctx.access_until IS NULL OR ctx.access_until>CURRENT_TIMESTAMP) THEN 0.15 ELSE 0 END
                              + LEAST(COALESCE(ctx.lifetime_value,0)/1000.0,0.25) AS score,
                            CASE
                              WHEN u.rating>=8 THEN 'На основании ваших оценок'
                              WHEN u.view_weight>0 THEN 'Похоже на просмотренное вами'
                              WHEN ctx.subscription_active=TRUE THEN 'Подборка для вашего тарифа'
                              ELSE 'Популярно среди зрителей' END AS reason
                     FROM content_signals c
                     LEFT JOIN user_signals u ON u.content_id=c.content_id AND u.user_id=?
                     LEFT JOIN (SELECT content_id,AVG(rating) community_rating FROM user_signals WHERE rating IS NOT NULL GROUP BY content_id) a
                       ON a.content_id=c.content_id
                     LEFT JOIN user_context ctx ON ctx.user_id=?
                     ORDER BY score DESC,c.content_id LIMIT ?
                     """)) {
            statement.setObject(1, userId);
            statement.setObject(2, userId);
            statement.setInt(3, Math.max(1, Math.min(limit, 100)));
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(new Row(rows.getObject(1, UUID.class), rows.getDouble(2), rows.getString(3)));
            }
            return result;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    private void upsertContent(Connection connection, UUID contentId) throws SQLException {
        if (contentId == null) return;
        try (PreparedStatement statement = connection.prepareStatement(
                "MERGE INTO content_signals KEY(content_id) VALUES (?,1.0,CURRENT_TIMESTAMP)")) {
            statement.setObject(1, contentId);
            statement.executeUpdate();
        }
    }

    private void updateRating(Connection connection, DomainEvent event) throws SQLException {
        if (event.userId() == null) return;
        UUID contentId = contentId(event);
        int rating = Integer.parseInt(event.payload().getOrDefault("score", "0"));
        upsertContent(connection, contentId);
        try (PreparedStatement statement = connection.prepareStatement("""
                MERGE INTO user_signals(user_id,content_id,view_weight,rating,updated_at)
                KEY(user_id,content_id)
                VALUES (?,?,COALESCE((SELECT view_weight FROM user_signals WHERE user_id=? AND content_id=?),0),?,CURRENT_TIMESTAMP)
                """)) {
            statement.setObject(1, event.userId());
            statement.setObject(2, contentId);
            statement.setObject(3, event.userId());
            statement.setObject(4, contentId);
            statement.setInt(5, rating);
            statement.executeUpdate();
        }
    }

    private void updateViewing(Connection connection, DomainEvent event) throws SQLException {
        if (event.userId() == null) return;
        UUID contentId = contentId(event);
        double weight = "VIEWING_COMPLETED".equals(event.type()) ? 1.0 : 0.3;
        upsertContent(connection, contentId);
        try (PreparedStatement statement = connection.prepareStatement("""
                MERGE INTO user_signals(user_id,content_id,view_weight,rating,updated_at)
                KEY(user_id,content_id)
                VALUES (?,?,GREATEST(?,COALESCE((SELECT view_weight FROM user_signals WHERE user_id=? AND content_id=?),0)),
                        (SELECT rating FROM user_signals WHERE user_id=? AND content_id=?),CURRENT_TIMESTAMP)
                """)) {
            statement.setObject(1, event.userId());
            statement.setObject(2, contentId);
            statement.setDouble(3, weight);
            statement.setObject(4, event.userId());
            statement.setObject(5, contentId);
            statement.setObject(6, event.userId());
            statement.setObject(7, contentId);
            statement.executeUpdate();
        }
    }

    private void updateSubscription(Connection connection, DomainEvent event, boolean active) throws SQLException {
        if (event.userId() == null) return;
        LocalDateTime accessUntil = parseTime(event.payload().get(active ? "endsAt" : "accessUntil"));
        try (PreparedStatement statement = connection.prepareStatement("""
                MERGE INTO user_context(user_id,subscription_active,plan_code,access_until,lifetime_value,updated_at)
                KEY(user_id) VALUES (?,?,?,?,COALESCE((SELECT lifetime_value FROM user_context WHERE user_id=?),0),CURRENT_TIMESTAMP)
                """)) {
            statement.setObject(1, event.userId());
            statement.setBoolean(2, active || accessUntil != null && accessUntil.isAfter(LocalDateTime.now()));
            statement.setString(3, event.payload().get("planCode"));
            statement.setObject(4, accessUntil);
            statement.setObject(5, event.userId());
            statement.executeUpdate();
        }
    }

    private void updateLifetimeValue(Connection connection, DomainEvent event) throws SQLException {
        if (event.userId() == null) return;
        BigDecimal amount = new BigDecimal(event.payload().getOrDefault("amount", "0"));
        try (PreparedStatement statement = connection.prepareStatement("""
                MERGE INTO user_context(user_id,subscription_active,plan_code,access_until,lifetime_value,updated_at)
                KEY(user_id) VALUES (?,
                  COALESCE((SELECT subscription_active FROM user_context WHERE user_id=?),FALSE),
                  (SELECT plan_code FROM user_context WHERE user_id=?),
                  (SELECT access_until FROM user_context WHERE user_id=?),
                  COALESCE((SELECT lifetime_value FROM user_context WHERE user_id=?),0)+?,CURRENT_TIMESTAMP)
                """)) {
            statement.setObject(1, event.userId());
            statement.setObject(2, event.userId());
            statement.setObject(3, event.userId());
            statement.setObject(4, event.userId());
            statement.setObject(5, event.userId());
            statement.setBigDecimal(6, amount);
            statement.executeUpdate();
        }
    }

    private UUID contentId(DomainEvent event) {
        String raw = event.payload().get("contentId");
        return raw == null || raw.isBlank() ? event.aggregateId() : UUID.fromString(raw);
    }

    private LocalDateTime parseTime(String value) {
        if (value == null || value.isBlank()) return null;
        return LocalDateTime.ofInstant(java.time.Instant.parse(value.endsWith("Z") ? value : value + "Z"), ZoneOffset.UTC);
    }

    private IllegalStateException failure(SQLException exception) {
        return new IllegalStateException("Ошибка пересчёта Recommendation", exception);
    }

    record Row(UUID contentId, double score, String reason) {}
}
