package by.bsuir.kinopotok.recommendation;

import by.bsuir.kinopotok.contracts.model.DomainEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class RecommendationEventConsumer {
    private static final Logger log = LoggerFactory.getLogger(RecommendationEventConsumer.class);
    private final RecommendationService service;

    public RecommendationEventConsumer(RecommendationService service) { this.service = service; }

    @KafkaListener(topics = "${kinopotok.kafka.topic:kinopotok.domain-events}")
    public void onEvent(DomainEvent event) {
        MDC.put("correlationId", event.correlationId());
        try {
            if (service.apply(event)) log.info("Recommendation обработал eventId={} type={}", event.eventId(), event.type());
            else log.info("Повтор Recommendation eventId={} пропущен", event.eventId());
        } finally {
            MDC.remove("correlationId");
        }
    }
}
