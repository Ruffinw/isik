package by.bsuir.kinopotok.playback;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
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
class PlaybackRepository {
    private static final String DATABASE = "playback";
    private final TransactionalEventStore events;

    PlaybackRepository(TransactionalEventStore events) {
        this.events = events;
        try (Connection connection = DatabaseSupport.open(DATABASE); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS viewings(
                      id UUID PRIMARY KEY,user_id UUID NOT NULL,content_id UUID NOT NULL,content_title VARCHAR(255) NOT NULL,
                      started_at TIMESTAMP NOT NULL,progress_sec INTEGER NOT NULL,completed BOOLEAN NOT NULL,
                      completed_at TIMESTAMP,device VARCHAR(32) NOT NULL,entitlement_expires_at TIMESTAMP,
                      UNIQUE(user_id,content_id,device))
                    """);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS playback_operations(request_id UUID PRIMARY KEY,viewing_id UUID NOT NULL)");
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    List<Row> history(UUID userId, int limit) {
        List<Row> result = new ArrayList<>();
        try (Connection connection = DatabaseSupport.open(DATABASE);
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT * FROM viewings WHERE user_id=? ORDER BY started_at DESC LIMIT ?")) {
            statement.setObject(1, userId);
            statement.setInt(2, Math.max(1, Math.min(limit, 100)));
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(map(rows));
            }
            return result;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    Optional<Row> byOperation(UUID requestId) {
        try (Connection connection = DatabaseSupport.open(DATABASE);
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT v.* FROM viewings v JOIN playback_operations o ON o.viewing_id=v.id WHERE o.request_id=?
                     """)) {
            statement.setObject(1, requestId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(row)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    Optional<Row> byId(UUID userId, UUID viewingId) {
        try (Connection connection = DatabaseSupport.open(DATABASE);
             PreparedStatement statement = connection.prepareStatement("SELECT * FROM viewings WHERE id=? AND user_id=?")) {
            statement.setObject(1, viewingId);
            statement.setObject(2, userId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(row)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    SaveResult save(UUID requestId, UUID userId, UUID contentId, String title, int progress, boolean completed,
                    String device, LocalDateTime entitlement, Function<SaveResult, DomainEvent> eventFactory) {
        Optional<Row> repeated = byOperation(requestId);
        if (repeated.isPresent()) return new SaveResult(repeated.get(), false);
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            Row existing = null;
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT * FROM viewings WHERE user_id=? AND content_id=? AND device=? FOR UPDATE")) {
                query.setObject(1, userId);
                query.setObject(2, contentId);
                query.setString(3, device);
                try (ResultSet row = query.executeQuery()) {
                    if (row.next()) existing = map(row);
                }
            }
            boolean justCompleted = completed && (existing == null || !existing.completed());
            UUID id = existing == null ? UUID.randomUUID() : existing.id();
            LocalDateTime startedAt = existing == null ? LocalDateTime.now() : existing.startedAt();
            if (existing == null) {
                try (PreparedStatement statement = connection.prepareStatement("INSERT INTO viewings VALUES (?,?,?,?,?,?,?,?,?,?)")) {
                    statement.setObject(1, id);
                    statement.setObject(2, userId);
                    statement.setObject(3, contentId);
                    statement.setString(4, title);
                    statement.setObject(5, startedAt);
                    statement.setInt(6, progress);
                    statement.setBoolean(7, completed);
                    statement.setObject(8, justCompleted ? LocalDateTime.now() : null);
                    statement.setString(9, device);
                    statement.setObject(10, entitlement);
                    statement.executeUpdate();
                }
            } else {
                try (PreparedStatement statement = connection.prepareStatement("""
                        UPDATE viewings SET progress_sec=?,completed=?,
                          completed_at=CASE WHEN completed=FALSE AND ?=TRUE THEN CURRENT_TIMESTAMP ELSE completed_at END,
                          entitlement_expires_at=? WHERE id=?
                        """)) {
                    statement.setInt(1, Math.max(existing.progressSec(), progress));
                    statement.setBoolean(2, existing.completed() || completed);
                    statement.setBoolean(3, completed);
                    statement.setObject(4, entitlement);
                    statement.setObject(5, id);
                    statement.executeUpdate();
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("INSERT INTO playback_operations VALUES (?,?)")) {
                statement.setObject(1, requestId);
                statement.setObject(2, id);
                statement.executeUpdate();
            }
            Row stored = byId(connection, id).orElseThrow();
            SaveResult result = new SaveResult(stored, justCompleted);
            events.append(connection, eventFactory.apply(result));
            connection.commit();
            return result;
        } catch (SQLException exception) {
            Optional<Row> concurrent = byOperation(requestId);
            if (concurrent.isPresent()) return new SaveResult(concurrent.get(), false);
            throw failure(exception);
        }
    }

    private Optional<Row> byId(Connection connection, UUID id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM viewings WHERE id=?")) {
            statement.setObject(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(row)) : Optional.empty();
            }
        }
    }

    private Row map(ResultSet row) throws SQLException {
        Timestamp startedAt = row.getTimestamp("started_at");
        return new Row(row.getObject("id", UUID.class), row.getObject("user_id", UUID.class),
                row.getObject("content_id", UUID.class), row.getInt("progress_sec"), row.getBoolean("completed"),
                row.getString("device"), startedAt.toLocalDateTime());
    }

    private IllegalStateException failure(SQLException exception) {
        return new IllegalStateException("Ошибка Playback", exception);
    }

    record Row(UUID id, UUID userId, UUID contentId, int progressSec, boolean completed,
               String device, LocalDateTime startedAt) {}
    record SaveResult(Row row, boolean justCompleted) {}
}
