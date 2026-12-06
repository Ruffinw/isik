package by.bsuir.kinopotok.contracts.port;

import by.bsuir.kinopotok.contracts.model.ViewingView;
import by.bsuir.kinopotok.contracts.model.WatchAccessView;
import java.util.List;
import java.util.UUID;

public interface PlaybackClient {
    List<ViewingView> getHistory(UUID userId, int limit);
    WatchAccessView checkWatchAccess(UUID userId, UUID contentId);
    ViewingView startWatching(UUID userId, UUID contentId, String device, UUID requestId);
    ViewingView updateProgress(UUID userId, UUID viewingId, int progressSec, UUID requestId);
    ViewingView recordProgress(UUID userId, UUID contentId, int progressSec, String device, UUID requestId);
}
