package by.bsuir.kinopotok.notification;

import by.bsuir.kinopotok.contracts.model.DomainEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class NotificationEventConsumer {
    private static final Logger log = LoggerFactory.getLogger(NotificationEventConsumer.class);
    private final NotificationService service;

    public NotificationEventConsumer(NotificationService service) { this.service = service; }

    @KafkaListener(topics = "${kinopotok.kafka.topic:kinopotok.domain-events}")
    public void onEvent(DomainEvent event) {
        MDC.put("correlationId", event.correlationId());
        try {
            if (service.event(event)) log.info("Notification обработал eventId={} type={}", event.eventId(), event.type());
            else log.info("Повтор Notification eventId={} пропущен", event.eventId());
        } finally {
            MDC.remove("correlationId");
        }
    }
}
