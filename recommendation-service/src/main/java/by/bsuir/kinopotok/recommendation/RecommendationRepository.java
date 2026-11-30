package by.bsuir.kinopotok.recommendation;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Repository
class RecommendationRepository {
    RecommendationRepository() {
        try (Connection connection = DatabaseSupport.open("recommendation");
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS recommendations (
                        id UUID PRIMARY KEY,
                        user_id UUID NOT NULL,
                        content_id UUID NOT NULL,
                        score NUMERIC(5,4) NOT NULL,
                        reason VARCHAR(120) NOT NULL,
                        generated_at TIMESTAMP NOT NULL,
                        UNIQUE(user_id, content_id)
                    )
                    """);
            statement.executeUpdate("""
                    MERGE INTO recommendations KEY(id) VALUES
                    ('55555555-5555-5555-5555-555555555551',
                     '00000000-0000-0000-0000-000000000001',
                     '11111111-1111-1111-1111-111111111113', 0.9800,
                     'Похоже на просмотренное вами', '2026-10-19 08:00:00'),
                    ('55555555-5555-5555-5555-555555555552',
                     '00000000-0000-0000-0000-000000000001',
                     '11111111-1111-1111-1111-111111111111', 0.8700,
                     'Популярно среди зрителей', '2026-10-19 08:00:00')
                    """);
        } catch (SQLException exception) {
            throw new IllegalStateException("Не удалось инициализировать базу Recommendation", exception);
        }
    }

    List<Row> findByUser(UUID userId, int limit) {
        List<Row> result = new ArrayList<>();
        try (Connection connection = DatabaseSupport.open("recommendation");
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT content_id, score, reason FROM recommendations
                     WHERE user_id = ? ORDER BY score DESC LIMIT ?
                     """)) {
            statement.setObject(1, userId);
            statement.setInt(2, Math.max(1, Math.min(limit, 100)));
            try (ResultSet row = statement.executeQuery()) {
                while (row.next()) {
                    result.add(new Row(row.getObject("content_id", UUID.class),
                            row.getDouble("score"), row.getString("reason")));
                }
            }
            return result;
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка чтения Recommendation", exception);
        }
    }

    record Row(UUID contentId, double score, String reason) {
    }
}
