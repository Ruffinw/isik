package by.bsuir.kinopotok.playback;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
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
class PlaybackRepository {
    PlaybackRepository() {
        try (Connection connection = DatabaseSupport.open("playback");
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS viewings (
                        id UUID PRIMARY KEY,
                        user_id UUID NOT NULL,
                        content_id UUID NOT NULL,
                        content_title VARCHAR(255) NOT NULL,
                        started_at TIMESTAMP NOT NULL,
                        progress_sec INTEGER NOT NULL,
                        completed BOOLEAN NOT NULL,
                        device VARCHAR(32) NOT NULL,
                        entitlement_expires_at TIMESTAMP
                    )
                    """);
            statement.executeUpdate("""
                    MERGE INTO viewings KEY(id) VALUES
                    ('44444444-4444-4444-4444-444444444441',
                     '00000000-0000-0000-0000-000000000001',
                     '11111111-1111-1111-1111-111111111111', 'Космический рубеж',
                     '2026-10-18 20:30:00', 3180, FALSE, 'WEB', '2026-10-31 12:00:00'),
                    ('44444444-4444-4444-4444-444444444442',
                     '00000000-0000-0000-0000-000000000001',
                     '11111111-1111-1111-1111-111111111112', 'Город дождя',
                     '2026-10-17 19:00:00', 3120, TRUE, 'SMART_TV', '2026-10-31 12:00:00')
                    """);
        } catch (SQLException exception) {
            throw new IllegalStateException("Не удалось инициализировать базу Playback", exception);
        }
    }

    List<ViewingRow> findByUser(UUID userId, int limit) {
        List<ViewingRow> result = new ArrayList<>();
        try (Connection connection = DatabaseSupport.open("playback");
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT * FROM viewings WHERE user_id = ? ORDER BY started_at DESC LIMIT ?
                     """)) {
            statement.setObject(1, userId);
            statement.setInt(2, Math.max(1, Math.min(limit, 100)));
            try (ResultSet row = statement.executeQuery()) {
                while (row.next()) {
                    result.add(new ViewingRow(
                            row.getObject("id", UUID.class), row.getObject("content_id", UUID.class),
                            row.getInt("progress_sec"), row.getBoolean("completed"), row.getString("device"),
                            row.getTimestamp("started_at").toLocalDateTime()
                    ));
                }
            }
            return result;
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка чтения Playback", exception);
        }
    }

    ViewingRow saveProgress(UUID userId, UUID contentId, String contentTitle, int progressSec,
                            boolean completed, String device, java.time.LocalDateTime entitlementExpiresAt) {
        UUID id = UUID.randomUUID();
        LocalDateTime startedAt = LocalDateTime.now();
        try (Connection connection = DatabaseSupport.open("playback");
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO viewings(id, user_id, content_id, content_title, started_at,
                                          progress_sec, completed, device, entitlement_expires_at)
                     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                     """)) {
            statement.setObject(1, id);
            statement.setObject(2, userId);
            statement.setObject(3, contentId);
            statement.setString(4, contentTitle);
            statement.setObject(5, startedAt);
            statement.setInt(6, progressSec);
            statement.setBoolean(7, completed);
            statement.setString(8, device);
            statement.setObject(9, entitlementExpiresAt);
            statement.executeUpdate();
            return new ViewingRow(id, contentId, progressSec, completed, device, startedAt);
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка сохранения Playback", exception);
        }
    }

    record ViewingRow(UUID id, UUID contentId, int progressSec, boolean completed,
                      String device, LocalDateTime startedAt) {
    }
}
