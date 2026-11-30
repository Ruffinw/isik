package by.bsuir.kinopotok.integration;

import by.bsuir.kinopotok.contracts.model.DomainEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "kinopotok.kafka.enabled", havingValue = "true")
public class KafkaDomainEventConsumer {
    private static final Logger log = LoggerFactory.getLogger(KafkaDomainEventConsumer.class);
    private final EventNotificationHandler handler;

    public KafkaDomainEventConsumer(EventNotificationHandler handler) {
        this.handler = handler;
    }

    @KafkaListener(topics = KafkaDomainEventPublisher.TOPIC, groupId = "notification-service")
    public void consume(DomainEvent event) {
        log.info("Kafka consumer получил событие type={} eventId={}", event.type(), event.eventId());
        handler.handle(event);
    }
}
