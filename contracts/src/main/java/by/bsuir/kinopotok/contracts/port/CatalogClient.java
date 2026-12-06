package by.bsuir.kinopotok.contracts.port;

import by.bsuir.kinopotok.contracts.model.ContentView;
import by.bsuir.kinopotok.contracts.model.CatalogSummaryView;
import by.bsuir.kinopotok.contracts.model.ContentFilter;
import by.bsuir.kinopotok.contracts.model.ContentSort;
import by.bsuir.kinopotok.contracts.model.ContentUpsert;
import by.bsuir.kinopotok.contracts.model.CategoryView;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface CatalogClient {
    ContentView getContent(UUID contentId);

    List<ContentView> getContentCards(Collection<UUID> contentIds);

    List<ContentView> listContent(ContentFilter filter, ContentSort sort, int limit, int offset);

    ContentView publishContent(UUID contentId, UUID requestId);

    ContentView rateContent(UUID userId, UUID contentId, int score, UUID requestId);

    ContentView upsertContent(ContentUpsert input, UUID requestId);

    CategoryView manageCategory(UUID id, String name, String slug, boolean delete, UUID requestId);

    List<CategoryView> listCategories();

    CatalogSummaryView getSummary(ContentFilter filter);
}
