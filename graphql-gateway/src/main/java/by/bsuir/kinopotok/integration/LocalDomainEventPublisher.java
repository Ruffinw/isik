package by.bsuir.kinopotok.integration;

import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.contracts.port.DomainEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "kinopotok.kafka.enabled", havingValue = "false", matchIfMissing = true)
public class LocalDomainEventPublisher implements DomainEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(LocalDomainEventPublisher.class);
    private final EventNotificationHandler handler;

    public LocalDomainEventPublisher(EventNotificationHandler handler) {
        this.handler = handler;
    }

    @Override
    public void publish(DomainEvent event) {
        log.debug("Локальная доставка события {} (профиль без Kafka)", event.type());
        handler.handle(event);
    }
}
