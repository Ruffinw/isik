package by.bsuir.kinopotok.integration;

import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.contracts.port.DomainEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "kinopotok.kafka.enabled", havingValue = "true")
public class KafkaDomainEventPublisher implements DomainEventPublisher {
    public static final String TOPIC = "kinopotok.domain-events";
    private static final Logger log = LoggerFactory.getLogger(KafkaDomainEventPublisher.class);
    private final KafkaTemplate<String, DomainEvent> kafkaTemplate;

    public KafkaDomainEventPublisher(KafkaTemplate<String, DomainEvent> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Override
    public void publish(DomainEvent event) {
        log.info("Kafka producer отправляет событие type={} eventId={}", event.type(), event.eventId());
        kafkaTemplate.send(TOPIC, event.userId() == null ? event.eventId().toString() : event.userId().toString(), event)
                .whenComplete((result, error) -> {
                    if (error != null) log.error("Ошибка публикации Kafka eventId={}", event.eventId(), error);
                    else log.info("Kafka событие {} опубликовано partition={} offset={}", event.eventId(),
                            result.getRecordMetadata().partition(), result.getRecordMetadata().offset());
                });
    }
}
