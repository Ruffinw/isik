package by.bsuir.kinopotok.notification;

import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.NotificationView;
import by.bsuir.kinopotok.contracts.model.NotificationSummaryView;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class NotificationService {
    private final NotificationRepository repository;

    public NotificationService(NotificationRepository repository) {
        this.repository = repository;
    }

    public List<NotificationView> getNotifications(UUID userId, boolean unreadOnly) {
        return repository.findByUser(userId, unreadOnly);
    }

    public NotificationSummaryView getSummary(UUID userId) {
        List<NotificationView> all = repository.findByUser(userId, false);
        return new NotificationSummaryView(all.size(), (int) all.stream().filter(item -> !item.read()).count());
    }

    public NotificationView markRead(UUID userId, UUID notificationId) {
        try {
            return repository.markRead(userId, notificationId);
        } catch (IllegalStateException exception) {
            throw new NotFoundException("Уведомление не найдено: " + notificationId);
        }
    }

    public NotificationView create(UUID userId, String type, String title, String body) {
        return repository.create(userId, type, title, body);
    }
}
