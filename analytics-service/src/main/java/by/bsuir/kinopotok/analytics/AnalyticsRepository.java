package by.bsuir.kinopotok.analytics;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.AnalyticsDashboardView;
import by.bsuir.kinopotok.contracts.model.ContentStatView;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Repository
class AnalyticsRepository {
    private static final String DATABASE = "analytics";

    AnalyticsRepository() {
        try (Connection connection = DatabaseSupport.open(DATABASE); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS analytics_events(
                      event_id UUID PRIMARY KEY,type VARCHAR(50) NOT NULL,user_id UUID,content_id UUID,
                      occurred_at TIMESTAMP NOT NULL,amount NUMERIC(12,2),rating INTEGER)
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS rating_state(
                      user_id UUID NOT NULL,content_id UUID NOT NULL,rating INTEGER NOT NULL,
                      updated_at TIMESTAMP NOT NULL,event_id UUID NOT NULL,
                      PRIMARY KEY(user_id,content_id))
                    """);
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    boolean apply(DomainEvent event) {
        UUID contentId = contentId(event);
        BigDecimal amount = event.payload().containsKey("amount") ? new BigDecimal(event.payload().get("amount")) : null;
        Integer rating = event.payload().containsKey("score") ? Integer.valueOf(event.payload().get("score")) : null;
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO analytics_events VALUES (?,?,?,?,?,?,?)")) {
                statement.setObject(1, event.eventId());
                statement.setString(2, event.type());
                statement.setObject(3, event.userId());
                statement.setObject(4, contentId);
                statement.setObject(5, LocalDateTime.ofInstant(event.occurredAt(), ZoneOffset.UTC));
                statement.setBigDecimal(6, amount);
                if (rating == null) statement.setNull(7, Types.INTEGER); else statement.setInt(7, rating);
                statement.executeUpdate();
            } catch (SQLException exception) {
                if ("23505".equals(exception.getSQLState())) {
                    connection.rollback();
                    return false;
                }
                throw exception;
            }
            if ("CONTENT_RATED".equals(event.type()) && event.userId() != null && contentId != null && rating != null) {
                try (PreparedStatement statement = connection.prepareStatement("""
                        MERGE INTO rating_state(user_id,content_id,rating,updated_at,event_id)
                        KEY(user_id,content_id) VALUES (?,?,?,?,?)
                        """)) {
                    statement.setObject(1, event.userId());
                    statement.setObject(2, contentId);
                    statement.setInt(3, rating);
                    statement.setObject(4, LocalDateTime.ofInstant(event.occurredAt(), ZoneOffset.UTC));
                    statement.setObject(5, event.eventId());
                    statement.executeUpdate();
                }
            }
            connection.commit();
            return true;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    AnalyticsDashboardView dashboard(LocalDate from, LocalDate to) {
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            long views = count(connection,
                    "SELECT COUNT(*) FROM analytics_events WHERE type='VIEWING_COMPLETED' AND occurred_at>=? AND occurred_at<?",
                    start, end);
            int uniqueViewers = (int) count(connection,
                    "SELECT COUNT(DISTINCT user_id) FROM analytics_events WHERE type IN ('VIEWING_PROGRESS','VIEWING_COMPLETED') AND occurred_at>=? AND occurred_at<?",
                    start, end);
            int subscriptions = (int) count(connection,
                    "SELECT COUNT(*) FROM analytics_events WHERE type IN ('SUBSCRIPTION_ACTIVATED','SUBSCRIPTION_RENEWED') AND occurred_at>=? AND occurred_at<?",
                    start, end);
            int cancelled = (int) count(connection,
                    "SELECT COUNT(*) FROM analytics_events WHERE type='SUBSCRIPTION_CANCELLED' AND occurred_at>=? AND occurred_at<?",
                    start, end);
            BigDecimal revenue;
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT COALESCE(SUM(amount),0) FROM analytics_events
                    WHERE type='PAYMENT_COMPLETED' AND occurred_at>=? AND occurred_at<?
                    """)) {
                statement.setObject(1, start);
                statement.setObject(2, end);
                try (ResultSet row = statement.executeQuery()) { row.next(); revenue = row.getBigDecimal(1); }
            }
            double conversion = uniqueViewers == 0 ? 0 : (double) subscriptions * 100 / uniqueViewers;
            return new AnalyticsDashboardView(views, uniqueViewers, subscriptions, cancelled, revenue, conversion,
                    top(connection, start, end));
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    private List<ContentStatView> top(Connection connection, LocalDateTime start, LocalDateTime end) throws SQLException {
        List<ContentStatView> result = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT ids.content_id,
                       COALESCE(v.views_count,0) AS views_count,
                       COALESCE(r.avg_rating,0) AS avg_rating,
                       COALESCE(r.ratings_count,0) AS ratings_count
                FROM (
                    SELECT DISTINCT content_id FROM analytics_events
                    WHERE content_id IS NOT NULL AND occurred_at>=? AND occurred_at<?
                    UNION
                    SELECT DISTINCT content_id FROM rating_state
                    WHERE updated_at>=? AND updated_at<?
                ) ids
                LEFT JOIN (
                    SELECT content_id,COUNT(*) views_count FROM analytics_events
                    WHERE type='VIEWING_COMPLETED' AND occurred_at>=? AND occurred_at<? GROUP BY content_id
                ) v ON v.content_id=ids.content_id
                LEFT JOIN (
                    SELECT content_id,AVG(rating) avg_rating,COUNT(*) ratings_count FROM rating_state
                    WHERE updated_at>=? AND updated_at<? GROUP BY content_id
                ) r ON r.content_id=ids.content_id
                ORDER BY views_count DESC,avg_rating DESC,ids.content_id
                LIMIT 5
                """)) {
            for (int index = 1; index <= 8; index += 2) {
                statement.setObject(index, start);
                statement.setObject(index + 1, end);
            }
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(new ContentStatView(rows.getObject(1, UUID.class), rows.getLong(2),
                        rows.getDouble(3), rows.getInt(4)));
            }
        }
        return result;
    }

    private long count(Connection connection, String sql, LocalDateTime start, LocalDateTime end) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, start);
            statement.setObject(2, end);
            try (ResultSet row = statement.executeQuery()) { row.next(); return row.getLong(1); }
        }
    }

    private UUID contentId(DomainEvent event) {
        String raw = event.payload().get("contentId");
        if (raw != null && !raw.isBlank()) return UUID.fromString(raw);
        return event.type().startsWith("CONTENT_") ? event.aggregateId() : null;
    }

    private IllegalStateException failure(SQLException exception) {
        return new IllegalStateException("Ошибка Analytics", exception);
    }
}
