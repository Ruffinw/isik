package by.bsuir.kinopotok.integration;

import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.notification.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class EventNotificationHandler {
    private static final Logger log = LoggerFactory.getLogger(EventNotificationHandler.class);
    private final NotificationService notificationService;

    public EventNotificationHandler(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    public void handle(DomainEvent event) {
        log.info("Обработка доменного события type={} eventId={} userId={}",
                event.type(), event.eventId(), event.userId());
        if (event.userId() == null) return;
        switch (event.type()) {
            case "SUBSCRIPTION_ACTIVATED" -> notificationService.create(event.userId(), event.type(),
                    "Подписка активирована", "Тариф " + event.payload().get("planCode") + " успешно подключён.");
            case "SUBSCRIPTION_CANCELLED" -> notificationService.create(event.userId(), event.type(),
                    "Подписка отменена", "Автопродление отключено.");
            case "VIEWING_COMPLETED" -> notificationService.create(event.userId(), event.type(),
                    "Просмотр завершён", "Вы завершили просмотр: " + event.payload().get("title"));
            default -> log.debug("Для события {} уведомление не требуется", event.type());
        }
    }
}
