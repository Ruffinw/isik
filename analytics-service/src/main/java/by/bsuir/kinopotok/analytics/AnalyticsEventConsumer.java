package by.bsuir.kinopotok.analytics;

import by.bsuir.kinopotok.contracts.model.DomainEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class AnalyticsEventConsumer {
    private static final Logger log = LoggerFactory.getLogger(AnalyticsEventConsumer.class);
    private final AnalyticsService service;

    public AnalyticsEventConsumer(AnalyticsService service) { this.service = service; }

    @KafkaListener(topics = "${kinopotok.kafka.topic:kinopotok.domain-events}")
    public void onEvent(DomainEvent event) {
        MDC.put("correlationId", event.correlationId());
        try {
            if (service.apply(event)) log.info("Analytics обновлён eventId={} type={}", event.eventId(), event.type());
            else log.info("Повтор Analytics eventId={} пропущен", event.eventId());
        } finally {
            MDC.remove("correlationId");
        }
    }
}
