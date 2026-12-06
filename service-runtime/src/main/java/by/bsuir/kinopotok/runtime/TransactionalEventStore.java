package by.bsuir.kinopotok.runtime;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Stores an event in the same database transaction as the aggregate change.
 * The Kafka publisher only transports committed rows from this table.
 */
@Component
@ConditionalOnProperty(name = "kinopotok.database-name")
public class TransactionalEventStore {
    private final ObjectMapper objectMapper;
    private final String databaseName;

    public TransactionalEventStore(ObjectMapper objectMapper,
                                   @Value("${kinopotok.database-name}") String databaseName) {
        this.objectMapper = objectMapper;
        this.databaseName = databaseName;
        try (Connection connection = DatabaseSupport.open(databaseName)) {
            ensureTable(connection);
        } catch (Exception exception) {
            throw new IllegalStateException("Не удалось создать transactional outbox", exception);
        }
    }

    public String databaseName() {
        return databaseName;
    }

    public void append(Connection transaction, DomainEvent event) throws SQLException {
        ensureTable(transaction);
        try (PreparedStatement statement = transaction.prepareStatement(
                "INSERT INTO outbox_events(event_id,payload,aggregate_key) VALUES (?,?,?)")) {
            statement.setObject(1, event.eventId());
            try {
                statement.setString(2, objectMapper.writeValueAsString(event));
            } catch (Exception exception) {
                throw new SQLException("Не удалось сериализовать обязательное событие", exception);
            }
            statement.setString(3, event.aggregateId() == null
                    ? event.eventId().toString() : event.aggregateId().toString());
            statement.executeUpdate();
        }
    }

    public void append(DomainEvent event) {
        try (Connection connection = DatabaseSupport.open(databaseName)) {
            connection.setAutoCommit(false);
            append(connection, event);
            connection.commit();
        } catch (Exception exception) {
            throw new IllegalStateException("Обязательное событие не удалось записать в outbox", exception);
        }
    }

    private void ensureTable(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS outbox_events(
                      event_id UUID PRIMARY KEY,
                      payload CLOB NOT NULL,
                      aggregate_key VARCHAR(64) NOT NULL,
                      created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      sent_at TIMESTAMP,
                      attempts INTEGER NOT NULL DEFAULT 0)
                    """);
        }
    }
}
