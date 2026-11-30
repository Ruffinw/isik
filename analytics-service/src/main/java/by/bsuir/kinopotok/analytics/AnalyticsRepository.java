package by.bsuir.kinopotok.analytics;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.AnalyticsDashboardView;
import by.bsuir.kinopotok.contracts.model.ContentStatView;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Repository
class AnalyticsRepository {
    AnalyticsRepository() {
        try (Connection connection = DatabaseSupport.open("analytics");
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS daily_stats (
                        stat_day DATE PRIMARY KEY,
                        views_count BIGINT NOT NULL,
                        unique_viewers INTEGER NOT NULL,
                        new_subs INTEGER NOT NULL,
                        cancelled_subs INTEGER NOT NULL,
                        revenue NUMERIC(12,2) NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS content_stats (
                        content_id UUID PRIMARY KEY,
                        views_count BIGINT NOT NULL,
                        ratings_count INTEGER NOT NULL,
                        avg_rating NUMERIC(3,2) NOT NULL,
                        updated_at TIMESTAMP NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    MERGE INTO daily_stats KEY(stat_day) VALUES
                    ('2026-10-17', 580, 410, 24, 3, 717.60),
                    ('2026-10-18', 720, 505, 31, 4, 926.90),
                    ('2026-10-19', 425, 337, 18, 2, 538.20)
                    """);
            statement.executeUpdate("""
                    MERGE INTO content_stats KEY(content_id) VALUES
                    ('11111111-1111-1111-1111-111111111113', 1220, 348, 9.10, '2026-10-19 08:00:00'),
                    ('11111111-1111-1111-1111-111111111111', 980, 275, 8.70, '2026-10-19 08:00:00'),
                    ('11111111-1111-1111-1111-111111111112', 760, 214, 8.20, '2026-10-19 08:00:00')
                    """);
        } catch (SQLException exception) {
            throw new IllegalStateException("Не удалось инициализировать базу Analytics", exception);
        }
    }

    AnalyticsDashboardView getDashboard(LocalDate from, LocalDate to) {
        String sql = """
                SELECT COALESCE(SUM(views_count), 0) views_count,
                       COALESCE(SUM(unique_viewers), 0) unique_viewers,
                       COALESCE(SUM(new_subs), 0) new_subs,
                       COALESCE(SUM(cancelled_subs), 0) cancelled_subs,
                       COALESCE(SUM(revenue), 0) revenue
                FROM daily_stats WHERE stat_day BETWEEN ? AND ?
                """;
        try (Connection connection = DatabaseSupport.open("analytics");
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, from);
            statement.setObject(2, to);
            try (ResultSet row = statement.executeQuery()) {
                row.next();
                return new AnalyticsDashboardView(
                        row.getLong("views_count"), row.getInt("unique_viewers"), row.getInt("new_subs"),
                        row.getInt("cancelled_subs"), row.getBigDecimal("revenue"), topContent(connection)
                );
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка чтения Analytics", exception);
        }
    }

    private List<ContentStatView> topContent(Connection connection) throws SQLException {
        List<ContentStatView> result = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT content_id, views_count, avg_rating FROM content_stats
                ORDER BY views_count DESC LIMIT 5
                """); ResultSet row = statement.executeQuery()) {
            while (row.next()) {
                result.add(new ContentStatView(row.getObject("content_id", java.util.UUID.class),
                        row.getLong("views_count"), row.getDouble("avg_rating")));
            }
        }
        return result;
    }
}
