package by.bsuir.kinopotok.contracts.port;

import by.bsuir.kinopotok.contracts.model.NotificationSummaryView;
import by.bsuir.kinopotok.contracts.model.NotificationView;
import java.util.List;
import java.util.UUID;

public interface NotificationClient {
    List<NotificationView> getNotifications(UUID userId, boolean unreadOnly);
    NotificationSummaryView getSummary(UUID userId);
    NotificationView markRead(UUID userId, UUID id, UUID requestId);
}
