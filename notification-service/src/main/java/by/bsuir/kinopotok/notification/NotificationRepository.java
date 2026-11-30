package by.bsuir.kinopotok.notification;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.NotificationView;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Repository
class NotificationRepository {
    NotificationRepository() {
        try (Connection connection = DatabaseSupport.open("notification");
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS notifications (
                        id UUID PRIMARY KEY,
                        user_id UUID NOT NULL,
                        type VARCHAR(40) NOT NULL,
                        title VARCHAR(160) NOT NULL,
                        body VARCHAR(1000) NOT NULL,
                        is_read BOOLEAN NOT NULL,
                        created_at TIMESTAMP NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    MERGE INTO notifications KEY(id) VALUES
                    ('77777777-7777-7777-7777-777777777771',
                     '00000000-0000-0000-0000-000000000001', 'WELCOME',
                     'Добро пожаловать', 'Ваша учётная запись Кинопотока готова.', TRUE,
                     '2026-10-01 11:55:00'),
                    ('77777777-7777-7777-7777-777777777772',
                     '00000000-0000-0000-0000-000000000001', 'CONTENT_PUBLISHED',
                     'Новая премьера', 'Фильм «Алгоритм сердца» уже доступен.', FALSE,
                     '2026-10-19 08:05:00'),
                    ('77777777-7777-7777-7777-777777777773',
                     '00000000-0000-0000-0000-000000000001', 'SUB_CHANGED',
                     'Подписка активна', 'Тариф PREMIUM действует до 31 октября.', FALSE,
                     '2026-10-01 12:00:10')
                    """);
        } catch (SQLException exception) {
            throw new IllegalStateException("Не удалось инициализировать базу Notification", exception);
        }
    }

    List<NotificationView> findByUser(UUID userId, boolean unreadOnly) {
        List<NotificationView> result = new ArrayList<>();
        String sql = "SELECT * FROM notifications WHERE user_id = ?"
                + (unreadOnly ? " AND is_read = FALSE" : "")
                + " ORDER BY created_at DESC";
        try (Connection connection = DatabaseSupport.open("notification");
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, userId);
            try (ResultSet row = statement.executeQuery()) {
                while (row.next()) {
                    result.add(new NotificationView(
                            row.getObject("id", UUID.class), row.getString("type"), row.getString("title"),
                            row.getString("body"), row.getBoolean("is_read"),
                            row.getTimestamp("created_at").toLocalDateTime()
                    ));
                }
            }
            return result;
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка чтения Notification", exception);
        }
    }

    NotificationView markRead(UUID userId, UUID notificationId) {
        try (Connection connection = DatabaseSupport.open("notification");
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE notifications SET is_read = TRUE WHERE id = ? AND user_id = ?
                     """)) {
            statement.setObject(1, notificationId);
            statement.setObject(2, userId);
            if (statement.executeUpdate() == 0) {
                throw new IllegalStateException("Уведомление не найдено");
            }
            return findByUser(userId, false).stream().filter(item -> item.id().equals(notificationId))
                    .findFirst().orElseThrow();
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка обновления Notification", exception);
        }
    }

    NotificationView create(UUID userId, String type, String title, String body) {
        UUID id = UUID.randomUUID();
        LocalDateTime createdAt = LocalDateTime.now();
        try (Connection connection = DatabaseSupport.open("notification");
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO notifications(id, user_id, type, title, body, is_read, created_at)
                     VALUES (?, ?, ?, ?, ?, FALSE, ?)
                     """)) {
            statement.setObject(1, id);
            statement.setObject(2, userId);
            statement.setString(3, type);
            statement.setString(4, title);
            statement.setString(5, body);
            statement.setObject(6, createdAt);
            statement.executeUpdate();
            return new NotificationView(id, type, title, body, false, createdAt);
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка создания Notification", exception);
        }
    }
}
