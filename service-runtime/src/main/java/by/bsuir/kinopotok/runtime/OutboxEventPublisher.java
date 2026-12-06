package by.bsuir.kinopotok.runtime;

import by.bsuir.kinopotok.contracts.DatabaseSupport;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.contracts.port.DomainEventPublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "kinopotok.kafka.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxEventPublisher implements DomainEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(OutboxEventPublisher.class);
    private final KafkaTemplate<Object, Object> template;
    private final ObjectMapper objectMapper;
    private final TransactionalEventStore eventStore;
    private final String database;
    private final String topic;

    public OutboxEventPublisher(KafkaTemplate<Object, Object> template, ObjectMapper objectMapper,
                                TransactionalEventStore eventStore,
                                @Value("${kinopotok.kafka.topic:kinopotok.domain-events}") String topic) {
        this.template = template;
        this.objectMapper = objectMapper;
        this.eventStore = eventStore;
        this.database = eventStore.databaseName();
        this.topic = topic;
    }

    @Override
    public void publish(DomainEvent event) {
        eventStore.append(event);
    }

    @Scheduled(fixedDelayString = "${kinopotok.kafka.outbox-delay:500}")
    public void flush() {
        for (Row row : pending()) {
            String previousCorrelation = MDC.get("correlationId");
            boolean correlationInstalled = false;
            try {
                DomainEvent event = objectMapper.readValue(row.payload(), DomainEvent.class);
                MDC.put("correlationId", event.correlationId());
                correlationInstalled = true;
                template.send(topic, row.aggregateKey(), event).get(5, TimeUnit.SECONDS);
                markSent(row.eventId());
                log.info("Outbox доставил eventId={} type={} correlationId={}",
                        event.eventId(), event.type(), event.correlationId());
            } catch (Exception exception) {
                markAttempt(row.eventId());
                log.warn("Событие eventId={} остаётся в outbox для повторной доставки", row.eventId(), exception);
            } finally {
                if (correlationInstalled) {
                    if (previousCorrelation == null) MDC.remove("correlationId");
                    else MDC.put("correlationId", previousCorrelation);
                }
            }
        }
    }

    private List<Row> pending() {
        List<Row> rows = new ArrayList<>();
        try (Connection connection = DatabaseSupport.open(database);
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT event_id,payload,aggregate_key FROM outbox_events WHERE sent_at IS NULL ORDER BY created_at LIMIT 100");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) rows.add(new Row(result.getObject(1, UUID.class), result.getString(2), result.getString(3)));
            return rows;
        } catch (Exception exception) {
            log.error("Не удалось прочитать outbox", exception);
            return List.of();
        }
    }

    private void markSent(UUID id) { update("UPDATE outbox_events SET sent_at=CURRENT_TIMESTAMP WHERE event_id=?", id); }
    private void markAttempt(UUID id) { update("UPDATE outbox_events SET attempts=attempts+1 WHERE event_id=?", id); }

    private void update(String sql, UUID id) {
        try (Connection connection = DatabaseSupport.open(database); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, id); statement.executeUpdate();
        } catch (Exception exception) { log.error("Не удалось обновить outbox eventId={}", id, exception); }
    }

    private record Row(UUID eventId, String payload, String aggregateKey) {}
}
