package by.bsuir.kinopotok.contracts.port;

import by.bsuir.kinopotok.contracts.model.ContentView;
import by.bsuir.kinopotok.contracts.model.CatalogSummaryView;
import by.bsuir.kinopotok.contracts.model.ContentFilter;
import by.bsuir.kinopotok.contracts.model.ContentSort;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface CatalogClient {
    ContentView getContent(UUID contentId);

    List<ContentView> getContentCards(Collection<UUID> contentIds);

    List<ContentView> listContent(ContentFilter filter, ContentSort sort, int limit, int offset);

    ContentView publishContent(UUID contentId);

    ContentView rateContent(UUID userId, UUID contentId, int score);

    CatalogSummaryView getSummary(ContentFilter filter);
}
