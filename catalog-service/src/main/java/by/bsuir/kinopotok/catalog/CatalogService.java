package by.bsuir.kinopotok.catalog;

import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.CatalogSummaryView;
import by.bsuir.kinopotok.contracts.model.CategoryView;
import by.bsuir.kinopotok.contracts.model.ContentFilter;
import by.bsuir.kinopotok.contracts.model.ContentSort;
import by.bsuir.kinopotok.contracts.model.ContentUpsert;
import by.bsuir.kinopotok.contracts.model.ContentView;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.runtime.RequestContext;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class CatalogService {
    private final CatalogRepository repository;
    private final CatalogCache cache;

    public CatalogService(CatalogRepository repository, CatalogCache cache) {
        this.repository = repository;
        this.cache = cache;
    }

    public ContentView getContent(UUID id) {
        return cache.get(id,
                () -> repository.updatedAt(id).orElseThrow(() -> new NotFoundException("Контент не найден: " + id)),
                () -> repository.findById(id).filter(content -> "PUBLISHED".equals(content.status()))
                        .orElseThrow(() -> new NotFoundException("Опубликованный контент не найден: " + id)));
    }

    public ContentView getAny(UUID id) {
        return repository.findById(id).orElseThrow(() -> new NotFoundException("Контент не найден: " + id));
    }

    public List<ContentView> list(ContentFilter filter, ContentSort sort, int limit, int offset) {
        ContentFilter actualFilter = filter == null ? ContentFilter.empty() : filter;
        ContentSort actualSort = sort == null ? ContentSort.defaults() : sort;
        boolean publishedOnly = publishedOnly(actualFilter);
        Comparator<ContentView> comparator = comparator(actualSort.field(), actualSort.direction())
                .thenComparing(ContentView::id);
        return repository.findAll().stream()
                .filter(content -> !publishedOnly || "PUBLISHED".equals(content.status()))
                .filter(content -> matches(content, actualFilter))
                .sorted(comparator)
                .skip(Math.max(0, offset))
                .limit(Math.max(1, Math.min(limit, 100)))
                .toList();
    }

    public synchronized ContentView publish(UUID id, UUID requestId) {
        Optional<UUID> repeated = repository.operation(requestId);
        if (repeated.isPresent()) return getAny(repeated.get());
        ContentView current = getAny(id);
        if (!"DRAFT".equals(current.status())) throw new BusinessRuleException("Публиковать можно только DRAFT");
        return cache.mutate(id, () -> repository.publish(id, requestId, value -> DomainEvent.of(
                        "CONTENT_PUBLISHED", RequestContext.current().userId(), id,
                        RequestContext.current().correlationId(), Map.of("title", value.title()))),
                () -> repository.updatedAt(id).orElseThrow(), () -> getAny(id));
    }

    public synchronized ContentView rate(UUID user, UUID id, int score, UUID requestId) {
        Optional<UUID> repeated = repository.operation(requestId);
        if (repeated.isPresent()) return getAny(repeated.get());
        if (score < 1 || score > 10) throw new BusinessRuleException("Оценка должна быть от 1 до 10");
        getContent(id);
        return cache.mutate(id, () -> repository.saveRating(user, id, score, requestId, value -> DomainEvent.of(
                        "CONTENT_RATED", user, id, RequestContext.current().correlationId(),
                        Map.of("contentId", id.toString(), "score", Integer.toString(score)))),
                () -> repository.updatedAt(id).orElseThrow(), () -> getAny(id));
    }

    public synchronized ContentView upsert(ContentUpsert input, UUID requestId) {
        Optional<UUID> repeated = repository.operation(requestId);
        if (repeated.isPresent()) return getAny(repeated.get());
        validate(input);
        UUID id = input.id() == null ? UUID.randomUUID() : input.id();
        ContentView before = repository.findById(id).orElse(null);
        ContentUpsert normalized = new ContentUpsert(id, input.title(), input.type(), input.description(), input.year(),
                input.durationMin(), input.ageRating(), normalizeStatus(input.status()),
                input.categoryIds() == null ? List.of() : input.categoryIds());
        boolean becomesPublished = "PUBLISHED".equals(normalized.status())
                && (before == null || !"PUBLISHED".equals(before.status()));
        return cache.mutate(id, () -> repository.upsert(normalized, requestId, value -> DomainEvent.of(
                        becomesPublished ? "CONTENT_PUBLISHED" : "CONTENT_UPSERTED",
                        RequestContext.current().userId(), value.id(), RequestContext.current().correlationId(),
                        Map.of("title", value.title(), "status", value.status()))),
                () -> repository.updatedAt(id).orElseThrow(), () -> getAny(id));
    }

    public synchronized CategoryView manageCategory(UUID id, String name, String slug, boolean delete, UUID requestId) {
        Optional<UUID> repeated = repository.operation(requestId);
        if (repeated.isPresent()) {
            return repository.categories().stream().filter(category -> category.id().equals(repeated.get()))
                    .findFirst().orElse(new CategoryView(repeated.get(), name == null ? "" : name, slug == null ? "" : slug));
        }
        if (!delete && (name == null || name.isBlank() || slug == null || slug.isBlank())) {
            throw new BusinessRuleException("Название и slug обязательны");
        }
        return repository.manageCategory(id, name, slug, delete, requestId, value -> DomainEvent.of(
                delete ? "CATEGORY_DELETED" : "CATEGORY_UPSERTED", RequestContext.current().userId(), value.id(),
                RequestContext.current().correlationId(), Map.of("name", value.name(), "slug", value.slug())));
    }

    public List<CategoryView> categories() { return repository.categories(); }

    public CatalogSummaryView summary(ContentFilter filter) {
        ContentFilter actualFilter = filter == null ? ContentFilter.empty() : filter;
        boolean publishedOnly = publishedOnly(actualFilter);
        List<ContentView> content = repository.findAll().stream()
                .filter(value -> !publishedOnly || "PUBLISHED".equals(value.status()))
                .filter(value -> matches(value, actualFilter))
                .toList();
        List<ContentView> published = content.stream().filter(value -> "PUBLISHED".equals(value.status())).toList();
        return new CatalogSummaryView(published.size(),
                published.stream().mapToDouble(ContentView::avgRating).average().orElse(0),
                published.stream().mapToLong(ContentView::popularity).sum());
    }

    private boolean publishedOnly(ContentFilter filter) {
        boolean staff = RequestContext.current().hasRole("EMPLOYEE") || RequestContext.current().hasRole("ADMIN");
        return !staff || filter.availableOnly() == null || filter.availableOnly();
    }

    private void validate(ContentUpsert input) {
        if (input.title() == null || input.title().isBlank()) throw new BusinessRuleException("Название обязательно");
        if (input.year() < 1888 || input.year() > LocalDateTime.now().getYear() + 5) throw new BusinessRuleException("Некорректный год");
        if (input.durationMin() <= 0) throw new BusinessRuleException("Продолжительность должна быть положительной");
        normalizeStatus(input.status());
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) return null;
        String normalized = status.toUpperCase();
        if (!List.of("DRAFT", "PUBLISHED").contains(normalized)) throw new BusinessRuleException("Допустимы статусы DRAFT и PUBLISHED");
        return normalized;
    }

    private boolean matches(ContentView content, ContentFilter filter) {
        return (filter.categorySlug() == null || content.categories().stream().anyMatch(category -> category.slug().equals(filter.categorySlug())))
                && (filter.minRating() == null || content.avgRating() >= filter.minRating())
                && (filter.yearFrom() == null || content.year() >= filter.yearFrom())
                && (filter.yearTo() == null || content.year() <= filter.yearTo());
    }

    private Comparator<ContentView> comparator(String field, String direction) {
        boolean ascending = "ASC".equalsIgnoreCase(direction);
        Comparator<LocalDateTime> publishedOrder = ascending
                ? Comparator.naturalOrder() : Comparator.reverseOrder();
        return switch (field == null ? "POPULARITY" : field.toUpperCase()) {
            case "RATING" -> ascending
                    ? Comparator.comparingDouble(ContentView::avgRating)
                    : Comparator.comparingDouble(ContentView::avgRating).reversed();
            case "PUBLISHED_AT" -> Comparator.comparing(ContentView::publishedAt,
                    Comparator.nullsLast(publishedOrder));
            default -> ascending
                    ? Comparator.comparingInt(ContentView::popularity)
                    : Comparator.comparingInt(ContentView::popularity).reversed();
        };
    }
}
