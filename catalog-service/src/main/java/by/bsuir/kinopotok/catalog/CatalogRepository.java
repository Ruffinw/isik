package by.bsuir.kinopotok.catalog;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.CategoryView;
import by.bsuir.kinopotok.contracts.model.ContentView;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class CatalogRepository {
    CatalogRepository() {
        try (Connection connection = DatabaseSupport.open("catalog");
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS content (
                        id UUID PRIMARY KEY,
                        title VARCHAR(255) NOT NULL,
                        type VARCHAR(16) NOT NULL,
                        description VARCHAR(1000),
                        release_year SMALLINT NOT NULL,
                        duration_min INTEGER NOT NULL,
                        age_rating VARCHAR(8) NOT NULL,
                        status VARCHAR(20) NOT NULL,
                        avg_rating NUMERIC(3,2) NOT NULL,
                        popularity INTEGER NOT NULL,
                        published_at TIMESTAMP
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS categories (
                        id UUID PRIMARY KEY,
                        name VARCHAR(80) NOT NULL,
                        slug VARCHAR(80) UNIQUE NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS content_categories (
                        content_id UUID NOT NULL,
                        category_id UUID NOT NULL,
                        PRIMARY KEY(content_id, category_id),
                        FOREIGN KEY(content_id) REFERENCES content(id),
                        FOREIGN KEY(category_id) REFERENCES categories(id)
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS ratings (
                        user_id UUID NOT NULL,
                        content_id UUID NOT NULL,
                        score INTEGER NOT NULL,
                        rated_at TIMESTAMP NOT NULL,
                        PRIMARY KEY(user_id, content_id),
                        FOREIGN KEY(content_id) REFERENCES content(id)
                    )
                    """);
            statement.executeUpdate("""
                    MERGE INTO categories KEY(id) VALUES
                    ('22222222-2222-2222-2222-222222222221', 'Научная фантастика', 'science-fiction'),
                    ('22222222-2222-2222-2222-222222222222', 'Драма', 'drama'),
                    ('22222222-2222-2222-2222-222222222223', 'Триллер', 'thriller')
                    """);
            statement.executeUpdate("""
                    MERGE INTO content KEY(id) VALUES
                    ('11111111-1111-1111-1111-111111111111', 'Космический рубеж', 'MOVIE',
                     'Экспедиция ищет новый дом для человечества.', 2025, 142, '12+', 'PUBLISHED', 8.70, 980, '2026-09-01 10:00:00'),
                    ('11111111-1111-1111-1111-111111111112', 'Город дождя', 'SERIES',
                     'Детектив возвращается в родной город.', 2024, 52, '16+', 'PUBLISHED', 8.20, 760, '2026-08-20 10:00:00'),
                    ('11111111-1111-1111-1111-111111111113', 'Алгоритм сердца', 'MOVIE',
                     'Инженер создаёт программу, способную понимать эмоции.', 2026, 118, '12+', 'PUBLISHED', 9.10, 1220, '2026-10-01 10:00:00'),
                    ('11111111-1111-1111-1111-111111111114', 'Архивная плёнка', 'MOVIE',
                     'Черновик карточки, скрытый от зрителя.', 2026, 96, '16+', 'DRAFT', 0.00, 0, NULL)
                    """);
            statement.executeUpdate("""
                    MERGE INTO content_categories KEY(content_id, category_id) VALUES
                    ('11111111-1111-1111-1111-111111111111', '22222222-2222-2222-2222-222222222221'),
                    ('11111111-1111-1111-1111-111111111112', '22222222-2222-2222-2222-222222222222'),
                    ('11111111-1111-1111-1111-111111111112', '22222222-2222-2222-2222-222222222223'),
                    ('11111111-1111-1111-1111-111111111113', '22222222-2222-2222-2222-222222222221'),
                    ('11111111-1111-1111-1111-111111111113', '22222222-2222-2222-2222-222222222222')
                    """);
        } catch (SQLException exception) {
            throw new IllegalStateException("Не удалось инициализировать базу Catalog", exception);
        }
    }

    List<ContentView> findAll() {
        List<ContentView> result = new ArrayList<>();
        try (Connection connection = DatabaseSupport.open("catalog");
             PreparedStatement statement = connection.prepareStatement("SELECT * FROM content");
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                result.add(mapContent(connection, resultSet));
            }
            return result;
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка чтения Catalog", exception);
        }
    }

    Optional<ContentView> findById(UUID id) {
        try (Connection connection = DatabaseSupport.open("catalog");
             PreparedStatement statement = connection.prepareStatement("SELECT * FROM content WHERE id = ?")) {
            statement.setObject(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(mapContent(connection, resultSet)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка чтения Catalog", exception);
        }
    }

    ContentView publish(UUID id) {
        try (Connection connection = DatabaseSupport.open("catalog");
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE content SET status = 'PUBLISHED', published_at = CURRENT_TIMESTAMP
                     WHERE id = ? AND status = 'DRAFT'
                     """)) {
            statement.setObject(1, id);
            if (statement.executeUpdate() == 0) {
                throw new IllegalStateException("Контент отсутствует или уже опубликован: " + id);
            }
            return findById(id).orElseThrow();
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка публикации Catalog", exception);
        }
    }

    ContentView saveRating(UUID userId, UUID contentId, int score) {
        try (Connection connection = DatabaseSupport.open("catalog")) {
            connection.setAutoCommit(false);
            try (PreparedStatement merge = connection.prepareStatement("""
                    MERGE INTO ratings (user_id, content_id, score, rated_at)
                    KEY(user_id, content_id) VALUES (?, ?, ?, CURRENT_TIMESTAMP)
                    """)) {
                merge.setObject(1, userId);
                merge.setObject(2, contentId);
                merge.setInt(3, score);
                merge.executeUpdate();
            }
            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE content SET avg_rating = (
                        SELECT AVG(score) FROM ratings WHERE content_id = ?
                    ), popularity = popularity + 1 WHERE id = ?
                    """)) {
                update.setObject(1, contentId);
                update.setObject(2, contentId);
                update.executeUpdate();
            }
            connection.commit();
            return findById(contentId).orElseThrow();
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка сохранения рейтинга Catalog", exception);
        }
    }

    private ContentView mapContent(Connection connection, ResultSet row) throws SQLException {
        UUID contentId = row.getObject("id", UUID.class);
        List<CategoryView> categories = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT c.id, c.name, c.slug FROM categories c
                JOIN content_categories cc ON cc.category_id = c.id
                WHERE cc.content_id = ? ORDER BY c.name
                """)) {
            statement.setObject(1, contentId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    categories.add(new CategoryView(
                            resultSet.getObject("id", UUID.class),
                            resultSet.getString("name"), resultSet.getString("slug")
                    ));
                }
            }
        }
        return new ContentView(
                contentId, row.getString("title"), row.getString("type"), row.getString("description"),
                row.getInt("release_year"), row.getInt("duration_min"), row.getString("age_rating"),
                row.getString("status"), row.getDouble("avg_rating"), row.getInt("popularity"),
                row.getTimestamp("published_at") == null ? null : row.getTimestamp("published_at").toLocalDateTime(),
                categories
        );
    }
}
