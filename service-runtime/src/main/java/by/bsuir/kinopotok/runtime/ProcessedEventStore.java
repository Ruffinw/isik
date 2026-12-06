package by.bsuir.kinopotok.runtime;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "kinopotok.kafka.enabled", havingValue = "true", matchIfMissing = true)
public class ProcessedEventStore {
    private final String database;

    public ProcessedEventStore(@Value("${kinopotok.database-name}") String databaseName) {
        database = databaseName;
        try (Connection connection = DatabaseSupport.open(database); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS processed_events(
                      event_id UUID NOT NULL, handler VARCHAR(100) NOT NULL, processed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      PRIMARY KEY(event_id, handler))
                    """);
        } catch (Exception exception) {
            throw new IllegalStateException("Не удалось создать хранилище идемпотентности consumer", exception);
        }
    }

    public boolean claim(UUID eventId, String handler) {
        try (Connection connection = DatabaseSupport.open(database);
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO processed_events(event_id,handler) VALUES (?,?)")) {
            statement.setObject(1, eventId); statement.setString(2, handler); statement.executeUpdate(); return true;
        } catch (java.sql.SQLException exception) {
            if ("23505".equals(exception.getSQLState())) return false;
            throw new IllegalStateException("Не удалось зарегистрировать событие для обработки", exception);
        }
    }

    /**
     * Releases a claim when the handler failed.  Kafka can then retry the same
     * event instead of treating a failed attempt as successfully processed.
     */
    public void release(UUID eventId, String handler) {
        try (Connection connection = DatabaseSupport.open(database);
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM processed_events WHERE event_id=? AND handler=?")) {
            statement.setObject(1, eventId);
            statement.setString(2, handler);
            statement.executeUpdate();
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException("Не удалось освободить событие для повторной обработки", exception);
        }
    }
}
