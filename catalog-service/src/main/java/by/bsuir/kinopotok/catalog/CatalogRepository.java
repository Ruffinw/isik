package by.bsuir.kinopotok.catalog;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.CategoryView;
import by.bsuir.kinopotok.contracts.model.ContentUpsert;
import by.bsuir.kinopotok.contracts.model.ContentView;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.runtime.TransactionalEventStore;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

@Repository
class CatalogRepository {
    private static final String DATABASE = "catalog";
    private final TransactionalEventStore events;

    CatalogRepository(TransactionalEventStore events) {
        this.events = events;
        try (Connection connection = DatabaseSupport.open(DATABASE); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS content(
                      id UUID PRIMARY KEY,title VARCHAR(255) NOT NULL,type VARCHAR(16) NOT NULL,description VARCHAR(1000),
                      release_year SMALLINT NOT NULL,duration_min INTEGER NOT NULL,age_rating VARCHAR(8) NOT NULL,
                      status VARCHAR(20) NOT NULL,avg_rating NUMERIC(4,2) NOT NULL,popularity INTEGER NOT NULL,
                      published_at TIMESTAMP,updated_at TIMESTAMP NOT NULL)
                    """);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS categories(id UUID PRIMARY KEY,name VARCHAR(80) NOT NULL,slug VARCHAR(80) UNIQUE NOT NULL)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS content_categories(content_id UUID NOT NULL,category_id UUID NOT NULL,PRIMARY KEY(content_id,category_id))");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS ratings(user_id UUID NOT NULL,content_id UUID NOT NULL,score INTEGER NOT NULL,rated_at TIMESTAMP NOT NULL,PRIMARY KEY(user_id,content_id))");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS catalog_operations(request_id UUID PRIMARY KEY,operation VARCHAR(32) NOT NULL,aggregate_id UUID NOT NULL)");
            boolean empty;
            try (ResultSet count = statement.executeQuery("SELECT COUNT(*) FROM content")) {
                count.next();
                empty = count.getLong(1) == 0;
            }
            if (empty) {
                statement.executeUpdate("""
                        INSERT INTO categories VALUES
                        ('22222222-2222-2222-2222-222222222221','Научная фантастика','science-fiction'),
                        ('22222222-2222-2222-2222-222222222222','Драма','drama'),
                        ('22222222-2222-2222-2222-222222222223','Триллер','thriller')
                        """);
                statement.executeUpdate("""
                        INSERT INTO content VALUES
                        ('11111111-1111-1111-1111-111111111111','Космический рубеж','MOVIE','Экспедиция ищет новый дом для человечества.',2025,142,'12+','PUBLISHED',8.70,980,'2026-09-01 10:00:00',CURRENT_TIMESTAMP),
                        ('11111111-1111-1111-1111-111111111112','Город дождя','SERIES','Детектив возвращается в родной город.',2024,52,'16+','PUBLISHED',8.20,760,'2026-08-20 10:00:00',CURRENT_TIMESTAMP),
                        ('11111111-1111-1111-1111-111111111113','Алгоритм сердца','MOVIE','Инженер создаёт программу, способную понимать эмоции.',2026,118,'12+','PUBLISHED',9.10,1220,'2026-10-01 10:00:00',CURRENT_TIMESTAMP),
                        ('11111111-1111-1111-1111-111111111114','Архивная плёнка','MOVIE','Черновик карточки, скрытый от зрителя.',2026,96,'16+','DRAFT',0.00,0,NULL,CURRENT_TIMESTAMP)
                        """);
                statement.executeUpdate("""
                        INSERT INTO content_categories VALUES
                        ('11111111-1111-1111-1111-111111111111','22222222-2222-2222-2222-222222222221'),
                        ('11111111-1111-1111-1111-111111111112','22222222-2222-2222-2222-222222222222'),
                        ('11111111-1111-1111-1111-111111111113','22222222-2222-2222-2222-222222222221')
                        """);
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    List<ContentView> findAll() {
        List<ContentView> result = new ArrayList<>();
        try (Connection connection = DatabaseSupport.open(DATABASE);
             PreparedStatement statement = connection.prepareStatement("SELECT * FROM content");
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) result.add(map(connection, rows));
            return result;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    Optional<ContentView> findById(UUID id) {
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            return findById(connection, id);
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    Optional<LocalDateTime> updatedAt(UUID id) {
        try (Connection connection = DatabaseSupport.open(DATABASE);
             PreparedStatement statement = connection.prepareStatement("SELECT updated_at FROM content WHERE id=?")) {
            statement.setObject(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(row.getTimestamp(1).toLocalDateTime()) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    List<CategoryView> categories() {
        List<CategoryView> result = new ArrayList<>();
        try (Connection connection = DatabaseSupport.open(DATABASE);
             PreparedStatement statement = connection.prepareStatement("SELECT * FROM categories ORDER BY name");
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) result.add(new CategoryView(rows.getObject(1, UUID.class), rows.getString(2), rows.getString(3)));
            return result;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    Optional<UUID> operation(UUID requestId) {
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            return operation(connection, requestId);
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    ContentView publish(UUID id, UUID requestId, Function<ContentView, DomainEvent> eventFactory) {
        return contentCommand(requestId, "PUBLISH", id, connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE content SET status='PUBLISHED',published_at=CURRENT_TIMESTAMP,updated_at=CURRENT_TIMESTAMP WHERE id=? AND status='DRAFT'")) {
                statement.setObject(1, id);
                if (statement.executeUpdate() == 0) throw new IllegalStateException("Контент отсутствует или уже опубликован");
            }
        }, eventFactory);
    }

    ContentView saveRating(UUID userId, UUID contentId, int score, UUID requestId,
                           Function<ContentView, DomainEvent> eventFactory) {
        return contentCommand(requestId, "RATE", contentId, connection -> {
            boolean existed;
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT 1 FROM ratings WHERE user_id=? AND content_id=?")) {
                query.setObject(1, userId);
                query.setObject(2, contentId);
                try (ResultSet row = query.executeQuery()) { existed = row.next(); }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "MERGE INTO ratings KEY(user_id,content_id) VALUES (?,?,?,CURRENT_TIMESTAMP)")) {
                statement.setObject(1, userId);
                statement.setObject(2, contentId);
                statement.setInt(3, score);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE content
                    SET avg_rating=(SELECT AVG(score) FROM ratings WHERE content_id=?),
                        popularity=popularity+?,updated_at=CURRENT_TIMESTAMP
                    WHERE id=?
                    """)) {
                statement.setObject(1, contentId);
                statement.setInt(2, existed ? 0 : 1);
                statement.setObject(3, contentId);
                statement.executeUpdate();
            }
        }, eventFactory);
    }

    ContentView upsert(ContentUpsert input, UUID requestId, Function<ContentView, DomainEvent> eventFactory) {
        UUID id = input.id();
        return contentCommand(requestId, "UPSERT", id, connection -> {
            boolean exists = findById(connection, id).isPresent();
            String requestedStatus = input.status() == null || input.status().isBlank() ? null : input.status().toUpperCase();
            if (exists) {
                String sql = requestedStatus == null
                        ? "UPDATE content SET title=?,type=?,description=?,release_year=?,duration_min=?,age_rating=?,updated_at=CURRENT_TIMESTAMP WHERE id=?"
                        : "UPDATE content SET title=?,type=?,description=?,release_year=?,duration_min=?,age_rating=?,status=?,published_at=CASE WHEN ?='PUBLISHED' AND published_at IS NULL THEN CURRENT_TIMESTAMP ELSE published_at END,updated_at=CURRENT_TIMESTAMP WHERE id=?";
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    bindContent(statement, input);
                    int index = 7;
                    if (requestedStatus != null) {
                        statement.setString(index++, requestedStatus);
                        statement.setString(index++, requestedStatus);
                    }
                    statement.setObject(index, id);
                    statement.executeUpdate();
                }
            } else {
                String status = requestedStatus == null ? "DRAFT" : requestedStatus;
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO content(title,type,description,release_year,duration_min,age_rating,updated_at,id,status,avg_rating,popularity,published_at)
                        VALUES (?,?,?,?,?,?,CURRENT_TIMESTAMP,?,?,0,0,CASE WHEN ?='PUBLISHED' THEN CURRENT_TIMESTAMP ELSE NULL END)
                        """)) {
                    bindContent(statement, input);
                    statement.setObject(7, id);
                    statement.setString(8, status);
                    statement.setString(9, status);
                    statement.executeUpdate();
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM content_categories WHERE content_id=?")) {
                statement.setObject(1, id);
                statement.executeUpdate();
            }
            for (UUID category : input.categoryIds()) {
                try (PreparedStatement statement = connection.prepareStatement("INSERT INTO content_categories VALUES (?,?)")) {
                    statement.setObject(1, id);
                    statement.setObject(2, category);
                    statement.executeUpdate();
                }
            }
        }, eventFactory);
    }

    CategoryView manageCategory(UUID id, String name, String slug, boolean delete, UUID requestId,
                                Function<CategoryView, DomainEvent> eventFactory) {
        Optional<UUID> repeated = operation(requestId);
        if (repeated.isPresent()) return categoryById(repeated.get()).orElse(new CategoryView(repeated.get(), "", ""));
        UUID actual = id == null ? UUID.randomUUID() : id;
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            CategoryView value;
            if (delete) {
                try (PreparedStatement used = connection.prepareStatement(
                        "SELECT 1 FROM content_categories WHERE category_id=? LIMIT 1")) {
                    used.setObject(1, actual);
                    try (ResultSet row = used.executeQuery()) {
                        if (row.next()) throw new IllegalStateException("Категория используется контентом");
                    }
                }
                value = categoryById(connection, actual).orElseThrow(() -> new IllegalStateException("Категория не найдена"));
                try (PreparedStatement statement = connection.prepareStatement("DELETE FROM categories WHERE id=?")) {
                    statement.setObject(1, actual);
                    statement.executeUpdate();
                }
            } else {
                try (PreparedStatement statement = connection.prepareStatement("MERGE INTO categories KEY(id) VALUES (?,?,?)")) {
                    statement.setObject(1, actual);
                    statement.setString(2, name);
                    statement.setString(3, slug);
                    statement.executeUpdate();
                }
                value = new CategoryView(actual, name, slug);
            }
            recordOperation(connection, requestId, "CATEGORY", actual);
            events.append(connection, eventFactory.apply(value));
            connection.commit();
            return value;
        } catch (SQLException exception) {
            Optional<UUID> concurrent = operation(requestId);
            if (concurrent.isPresent()) return categoryById(concurrent.get()).orElse(new CategoryView(concurrent.get(), name, slug));
            throw failure(exception);
        }
    }

    private ContentView contentCommand(UUID requestId, String operation, UUID id, SqlMutation mutation,
                                       Function<ContentView, DomainEvent> eventFactory) {
        Optional<UUID> repeated = operation(requestId);
        if (repeated.isPresent()) return findById(repeated.get()).orElseThrow();
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            mutation.apply(connection);
            ContentView value = findById(connection, id).orElseThrow();
            recordOperation(connection, requestId, operation, id);
            events.append(connection, eventFactory.apply(value));
            connection.commit();
            return value;
        } catch (SQLException exception) {
            Optional<UUID> concurrent = operation(requestId);
            if (concurrent.isPresent()) return findById(concurrent.get()).orElseThrow();
            throw failure(exception);
        }
    }

    private Optional<ContentView> findById(Connection connection, UUID id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM content WHERE id=?")) {
            statement.setObject(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(connection, row)) : Optional.empty();
            }
        }
    }

    private Optional<CategoryView> categoryById(UUID id) {
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            return categoryById(connection, id);
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    private Optional<CategoryView> categoryById(Connection connection, UUID id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT id,name,slug FROM categories WHERE id=?")) {
            statement.setObject(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(new CategoryView(row.getObject(1, UUID.class), row.getString(2), row.getString(3))) : Optional.empty();
            }
        }
    }

    private Optional<UUID> operation(Connection connection, UUID requestId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT aggregate_id FROM catalog_operations WHERE request_id=?")) {
            statement.setObject(1, requestId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(row.getObject(1, UUID.class)) : Optional.empty();
            }
        }
    }

    private void recordOperation(Connection connection, UUID requestId, String operation, UUID id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("INSERT INTO catalog_operations VALUES (?,?,?)")) {
            statement.setObject(1, requestId);
            statement.setString(2, operation);
            statement.setObject(3, id);
            statement.executeUpdate();
        }
    }

    private void bindContent(PreparedStatement statement, ContentUpsert input) throws SQLException {
        statement.setString(1, input.title());
        statement.setString(2, input.type());
        statement.setString(3, input.description());
        statement.setInt(4, input.year());
        statement.setInt(5, input.durationMin());
        statement.setString(6, input.ageRating());
    }

    private ContentView map(Connection connection, ResultSet row) throws SQLException {
        UUID id = row.getObject("id", UUID.class);
        List<CategoryView> categories = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT c.id,c.name,c.slug FROM categories c
                JOIN content_categories cc ON cc.category_id=c.id
                WHERE cc.content_id=? ORDER BY c.name
                """)) {
            statement.setObject(1, id);
            try (ResultSet categoryRows = statement.executeQuery()) {
                while (categoryRows.next()) categories.add(new CategoryView(
                        categoryRows.getObject(1, UUID.class), categoryRows.getString(2), categoryRows.getString(3)));
            }
        }
        Timestamp published = row.getTimestamp("published_at");
        Timestamp updated = row.getTimestamp("updated_at");
        return new ContentView(id, row.getString("title"), row.getString("type"), row.getString("description"),
                row.getInt("release_year"), row.getInt("duration_min"), row.getString("age_rating"),
                row.getString("status"), row.getDouble("avg_rating"), row.getInt("popularity"),
                published == null ? null : published.toLocalDateTime(), categories, updated.toLocalDateTime());
    }

    private IllegalStateException failure(SQLException exception) {
        return new IllegalStateException("Ошибка Catalog", exception);
    }

    @FunctionalInterface
    private interface SqlMutation {
        void apply(Connection connection) throws SQLException;
    }
}
