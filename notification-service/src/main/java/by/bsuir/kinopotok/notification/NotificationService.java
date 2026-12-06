package by.bsuir.kinopotok.notification;

import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.contracts.model.NotificationSummaryView;
import by.bsuir.kinopotok.contracts.model.NotificationView;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class NotificationService {
    private final NotificationRepository repository;
    private final IdentityRecipientsClient recipients;

    public NotificationService(NotificationRepository repository, IdentityRecipientsClient recipients) {
        this.repository = repository;
        this.recipients = recipients;
    }

    public List<NotificationView> get(UUID userId, boolean unreadOnly) { return repository.find(userId, unreadOnly); }

    public NotificationSummaryView summary(UUID userId) {
        List<NotificationView> notifications = get(userId, false);
        return new NotificationSummaryView(notifications.size(),
                (int) notifications.stream().filter(notification -> !notification.read()).count());
    }

    public NotificationView mark(UUID requestId, UUID userId, UUID id) {
        try {
            return repository.mark(requestId, userId, id);
        } catch (IllegalStateException exception) {
            throw new NotFoundException("Уведомление не найдено: " + id);
        }
    }

    public boolean event(DomainEvent event) {
        List<NotificationRepository.Target> targets = new ArrayList<>();
        if ("CONTENT_PUBLISHED".equals(event.type())) {
            String title = event.payload().getOrDefault("title", "Новый контент");
            for (UUID userId : recipients.clients()) targets.add(new NotificationRepository.Target(
                    userId, event.type(), "Новая премьера", title + " уже доступен."));
        } else if (event.userId() != null) {
            NotificationRepository.Target target = switch (event.type()) {
                case "SUBSCRIPTION_ACTIVATED" -> new NotificationRepository.Target(event.userId(), event.type(),
                        "Подписка активирована", "Тариф " + event.payload().get("planCode") + " подключён.");
                case "SUBSCRIPTION_RENEWED" -> new NotificationRepository.Target(event.userId(), event.type(),
                        "Подписка продлена", "Новый срок: " + event.payload().get("endsAt"));
                case "SUBSCRIPTION_CANCELLED" -> new NotificationRepository.Target(event.userId(), event.type(),
                        "Автопродление отключено", "Доступ сохранён до " + event.payload().get("accessUntil"));
                case "PAYMENT_COMPLETED" -> new NotificationRepository.Target(event.userId(), event.type(),
                        "Платёж принят", "Оплачено " + event.payload().get("amount") + " " + event.payload().get("currency"));
                case "VIEWING_COMPLETED" -> new NotificationRepository.Target(event.userId(), event.type(),
                        "Просмотр завершён", event.payload().getOrDefault("title", "Контент"));
                default -> null;
            };
            if (target != null) targets.add(target);
        }
        return repository.applyEvent(event.eventId(), targets);
    }
}
