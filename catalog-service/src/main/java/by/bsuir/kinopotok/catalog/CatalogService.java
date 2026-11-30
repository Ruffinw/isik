package by.bsuir.kinopotok.catalog;

import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.model.CatalogSummaryView;
import by.bsuir.kinopotok.contracts.model.ContentFilter;
import by.bsuir.kinopotok.contracts.model.ContentSort;
import by.bsuir.kinopotok.contracts.model.ContentView;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.contracts.port.DomainEventPublisher;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class CatalogService {
    private final CatalogRepository repository;
    private final DomainEventPublisher eventPublisher;

    public CatalogService(CatalogRepository repository, DomainEventPublisher eventPublisher) {
        this.repository = repository;
        this.eventPublisher = eventPublisher;
    }

    public ContentView getContent(UUID id) {
        return repository.findById(id)
                .filter(content -> "PUBLISHED".equals(content.status()))
                .orElseThrow(() -> new NotFoundException("Опубликованный контент не найден: " + id));
    }

    public List<ContentView> listContent(ContentFilter filter, ContentSort sort, int limit, int offset) {
        ContentFilter actualFilter = filter == null ? ContentFilter.empty() : filter;
        ContentSort actualSort = sort == null ? ContentSort.defaults() : sort;
        Comparator<ContentView> comparator = comparator(actualSort.field());
        if (!"ASC".equalsIgnoreCase(actualSort.direction())) {
            comparator = comparator.reversed();
        }

        return repository.findAll().stream()
                .filter(content -> "PUBLISHED".equals(content.status()))
                .filter(content -> matches(content, actualFilter))
                .sorted(comparator)
                .skip(Math.max(0, offset))
                .limit(Math.max(1, Math.min(limit, 100)))
                .toList();
    }

    public ContentView publishContent(UUID contentId) {
        ContentView content = repository.findById(contentId)
                .orElseThrow(() -> new NotFoundException("Контент не найден: " + contentId));
        if (!"DRAFT".equals(content.status())) {
            throw new BusinessRuleException("Публиковать можно только контент в статусе DRAFT");
        }
        ContentView published = repository.publish(contentId);
        eventPublisher.publish(DomainEvent.of("CONTENT_PUBLISHED", null, contentId,
                Map.of("title", published.title())));
        return published;
    }

    public ContentView rateContent(UUID userId, UUID contentId, int score) {
        if (score < 1 || score > 10) {
            throw new BusinessRuleException("Оценка должна находиться в диапазоне от 1 до 10");
        }
        getContent(contentId);
        ContentView updated = repository.saveRating(userId, contentId, score);
        eventPublisher.publish(DomainEvent.of("CONTENT_RATED", userId, contentId,
                Map.of("score", Integer.toString(score))));
        return updated;
    }

    public CatalogSummaryView getSummary(ContentFilter filter) {
        ContentFilter actualFilter = filter == null ? ContentFilter.empty() : filter;
        List<ContentView> items = repository.findAll().stream()
                .filter(content -> "PUBLISHED".equals(content.status()))
                .filter(content -> matches(content, actualFilter))
                .toList();
        return new CatalogSummaryView(items.size(),
                items.stream().mapToDouble(ContentView::avgRating).average().orElse(0),
                items.stream().mapToLong(ContentView::popularity).sum());
    }

    private boolean matches(ContentView content, ContentFilter filter) {
        return (filter.categorySlug() == null || content.categories().stream()
                .anyMatch(category -> category.slug().equals(filter.categorySlug())))
                && (filter.minRating() == null || content.avgRating() >= filter.minRating())
                && (filter.yearFrom() == null || content.year() >= filter.yearFrom())
                && (filter.yearTo() == null || content.year() <= filter.yearTo());
    }

    private Comparator<ContentView> comparator(String field) {
        return switch (field == null ? "POPULARITY" : field.toUpperCase(Locale.ROOT)) {
            case "RATING" -> Comparator.comparingDouble(ContentView::avgRating);
            case "PUBLISHED_AT" -> Comparator.comparing(ContentView::publishedAt,
                    Comparator.nullsLast(Comparator.naturalOrder()));
            default -> Comparator.comparingInt(ContentView::popularity);
        };
    }

}
