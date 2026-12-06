package by.bsuir.kinopotok.notification;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.NotificationView;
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

@Repository
class NotificationRepository {
    private static final String DATABASE = "notification";

    NotificationRepository() {
        try (Connection connection = DatabaseSupport.open(DATABASE); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS notifications(
                      id UUID PRIMARY KEY,event_id UUID,user_id UUID NOT NULL,type VARCHAR(50) NOT NULL,
                      title VARCHAR(160) NOT NULL,body VARCHAR(1000) NOT NULL,is_read BOOLEAN NOT NULL,
                      created_at TIMESTAMP NOT NULL,UNIQUE(event_id,user_id))
                    """);
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS notification_operations(request_id UUID PRIMARY KEY,notification_id UUID NOT NULL)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS notification_events(event_id UUID PRIMARY KEY,processed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP)");
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    List<NotificationView> find(UUID userId, boolean unreadOnly) {
        List<NotificationView> result = new ArrayList<>();
        String sql = "SELECT * FROM notifications WHERE user_id=?" + (unreadOnly ? " AND is_read=FALSE" : "")
                + " ORDER BY created_at DESC";
        try (Connection connection = DatabaseSupport.open(DATABASE);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(map(rows));
            }
            return result;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    boolean applyEvent(UUID eventId, List<Target> targets) {
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO notification_events(event_id) VALUES (?)")) {
                statement.setObject(1, eventId);
                statement.executeUpdate();
            } catch (SQLException exception) {
                if ("23505".equals(exception.getSQLState())) {
                    connection.rollback();
                    return false;
                }
                throw exception;
            }
            LocalDateTime createdAt = LocalDateTime.now();
            for (Target target : targets) {
                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO notifications VALUES (?,?,?,?,?,?,FALSE,?)")) {
                    statement.setObject(1, UUID.randomUUID());
                    statement.setObject(2, eventId);
                    statement.setObject(3, target.userId());
                    statement.setString(4, target.type());
                    statement.setString(5, target.title());
                    statement.setString(6, target.body());
                    statement.setObject(7, createdAt);
                    statement.executeUpdate();
                }
            }
            connection.commit();
            return true;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    NotificationView mark(UUID requestId, UUID userId, UUID notificationId) {
        try (Connection connection = DatabaseSupport.open(DATABASE)) {
            connection.setAutoCommit(false);
            UUID actualId = operation(connection, requestId).orElse(notificationId);
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE notifications SET is_read=TRUE WHERE id=? AND user_id=?")) {
                statement.setObject(1, actualId);
                statement.setObject(2, userId);
                if (statement.executeUpdate() == 0) throw new IllegalStateException("Уведомление не найдено");
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "MERGE INTO notification_operations KEY(request_id) VALUES (?,?)")) {
                statement.setObject(1, requestId);
                statement.setObject(2, actualId);
                statement.executeUpdate();
            }
            NotificationView value = findById(connection, actualId).orElseThrow();
            connection.commit();
            return value;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    private Optional<UUID> operation(Connection connection, UUID requestId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT notification_id FROM notification_operations WHERE request_id=?")) {
            statement.setObject(1, requestId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(row.getObject(1, UUID.class)) : Optional.empty();
            }
        }
    }

    private Optional<NotificationView> findById(Connection connection, UUID id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM notifications WHERE id=?")) {
            statement.setObject(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(map(row)) : Optional.empty();
            }
        }
    }

    private NotificationView map(ResultSet row) throws SQLException {
        Timestamp createdAt = row.getTimestamp("created_at");
        return new NotificationView(row.getObject("id", UUID.class), row.getString("type"), row.getString("title"),
                row.getString("body"), row.getBoolean("is_read"), createdAt.toLocalDateTime());
    }

    private IllegalStateException failure(SQLException exception) {
        return new IllegalStateException("Ошибка Notification", exception);
    }

    record Target(UUID userId, String type, String title, String body) {}
}
