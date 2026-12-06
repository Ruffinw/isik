package by.bsuir.kinopotok.playback;

import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.ContentView;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.contracts.model.EntitlementView;
import by.bsuir.kinopotok.contracts.model.ViewingView;
import by.bsuir.kinopotok.contracts.model.WatchAccessView;
import by.bsuir.kinopotok.runtime.RequestContext;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class PlaybackService {
    private final PlaybackRepository repository;
    private final PlaybackDependencies dependencies;

    public PlaybackService(PlaybackRepository repository, PlaybackDependencies dependencies) {
        this.repository = repository;
        this.dependencies = dependencies;
    }

    public List<ViewingView> history(UUID userId, int limit) {
        return repository.history(userId, limit).stream().map(this::view).toList();
    }

    public WatchAccessView access(UUID userId, UUID contentId) {
        EntitlementView entitlement = dependencies.entitlement(userId);
        ContentView content = dependencies.content(contentId);
        boolean allowed = entitlement.active() && "PUBLISHED".equals(content.status());
        return new WatchAccessView(allowed, allowed ? "Доступ разрешён" : "Нужна активная подписка", content, entitlement);
    }

    public ViewingView start(UUID requestId, UUID userId, UUID contentId, String device) {
        return progress(requestId, userId, contentId, 0, device);
    }

    public ViewingView update(UUID requestId, UUID userId, UUID viewingId, int progressSec) {
        PlaybackRepository.Row viewing = repository.byId(userId, viewingId)
                .orElseThrow(() -> new NotFoundException("Просмотр не найден: " + viewingId));
        return progress(requestId, userId, viewing.contentId(), progressSec, viewing.device());
    }

    public ViewingView progress(UUID requestId, UUID userId, UUID contentId, int progressSec, String device) {
        PlaybackRepository.Row repeated = repository.byOperation(requestId).orElse(null);
        if (repeated != null) return view(repeated);
        WatchAccessView access = access(userId, contentId);
        if (!access.allowed()) throw new BusinessRuleException(access.reason());
        int durationSec = access.content().durationMin() * 60;
        if (progressSec < 0 || progressSec > durationSec) throw new BusinessRuleException("Некорректный прогресс");
        boolean completed = progressSec >= Math.floor(durationSec * 0.9);
        String actualDevice = device == null || device.isBlank() ? "WEB" : device.toUpperCase();
        PlaybackRepository.SaveResult result = repository.save(requestId, userId, contentId, access.content().title(),
                progressSec, completed, actualDevice, access.entitlement().expiresAt(), saved -> DomainEvent.of(
                        saved.justCompleted() ? "VIEWING_COMPLETED" : "VIEWING_PROGRESS", userId, saved.row().id(),
                        RequestContext.current().correlationId(), Map.of("contentId", contentId.toString(),
                                "title", access.content().title(), "progressSec", Integer.toString(progressSec))));
        PlaybackRepository.Row stored = result.row();
        return new ViewingView(stored.id(), access.content(), stored.progressSec(), stored.completed(),
                stored.device(), stored.startedAt());
    }

    private ViewingView view(PlaybackRepository.Row row) {
        return new ViewingView(row.id(), dependencies.content(row.contentId()), row.progressSec(), row.completed(),
                row.device(), row.startedAt());
    }
}
