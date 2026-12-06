package by.bsuir.kinopotok.runtime;

import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.contracts.port.DomainEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "kinopotok.kafka.enabled", havingValue = "false")
public class LocalEventPublisher implements DomainEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(LocalEventPublisher.class);
    @Override public void publish(DomainEvent event) {
        log.debug("Тестовый локальный publisher принял eventId={} type={}", event.eventId(), event.type());
    }
}
