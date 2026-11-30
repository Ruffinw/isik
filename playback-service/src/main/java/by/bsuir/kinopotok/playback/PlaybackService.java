package by.bsuir.kinopotok.playback;

import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.model.ContentView;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.contracts.model.EntitlementView;
import by.bsuir.kinopotok.contracts.model.ViewingView;
import by.bsuir.kinopotok.contracts.port.CatalogClient;
import by.bsuir.kinopotok.contracts.port.DomainEventPublisher;
import by.bsuir.kinopotok.contracts.port.SubscriptionClient;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class PlaybackService {
    private final PlaybackRepository repository;
    private final CatalogClient catalogClient;
    private final SubscriptionClient subscriptionClient;
    private final DomainEventPublisher eventPublisher;

    public PlaybackService(PlaybackRepository repository,
                           CatalogClient catalogClient,
                           SubscriptionClient subscriptionClient,
                           DomainEventPublisher eventPublisher) {
        this.repository = repository;
        this.catalogClient = catalogClient;
        this.subscriptionClient = subscriptionClient;
        this.eventPublisher = eventPublisher;
    }

    public List<ViewingView> getHistory(UUID userId, int limit) {
        return repository.findByUser(userId, limit).stream()
                .map(row -> new ViewingView(
                        row.id(), catalogClient.getContent(row.contentId()), row.progressSec(),
                        row.completed(), row.device(), row.startedAt()
                ))
                .toList();
    }

    public WatchAccess checkWatchAccess(UUID userId, UUID contentId) {
        EntitlementView entitlement = subscriptionClient.checkEntitlement(userId);
        ContentView content = catalogClient.getContent(contentId);
        boolean allowed = entitlement.active() && "PUBLISHED".equals(content.status());
        return new WatchAccess(allowed,
                allowed ? "Доступ разрешён" : "Нужна активная подписка",
                content, entitlement);
    }

    public ViewingView recordProgress(UUID userId, UUID contentId, int progressSec, String device) {
        WatchAccess access = checkWatchAccess(userId, contentId);
        if (!access.allowed()) {
            throw new BusinessRuleException(access.reason());
        }
        if (progressSec < 0) {
            throw new BusinessRuleException("Прогресс просмотра не может быть отрицательным");
        }
        int durationSec = access.content().durationMin() * 60;
        if (progressSec > durationSec) {
            throw new BusinessRuleException("Прогресс просмотра превышает длительность контента");
        }
        boolean completed = progressSec >= Math.floor(durationSec * 0.9);
        String actualDevice = device == null || device.isBlank() ? "WEB" : device.toUpperCase();
        PlaybackRepository.ViewingRow row = repository.saveProgress(userId, contentId,
                access.content().title(), progressSec, completed, actualDevice, access.entitlement().expiresAt());
        eventPublisher.publish(DomainEvent.of(completed ? "VIEWING_COMPLETED" : "VIEWING_PROGRESS",
                userId, row.id(), Map.of("contentId", contentId.toString(),
                        "title", access.content().title(), "progressSec", Integer.toString(progressSec))));
        return new ViewingView(row.id(), access.content(), row.progressSec(), row.completed(),
                row.device(), row.startedAt());
    }

    public record WatchAccess(boolean allowed, String reason, ContentView content, EntitlementView entitlement) {
    }
}
