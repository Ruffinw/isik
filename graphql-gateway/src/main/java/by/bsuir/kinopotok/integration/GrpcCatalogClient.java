package by.bsuir.kinopotok.integration;

import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.CatalogSummaryView;
import by.bsuir.kinopotok.contracts.model.CategoryView;
import by.bsuir.kinopotok.contracts.model.ContentFilter;
import by.bsuir.kinopotok.contracts.model.ContentSort;
import by.bsuir.kinopotok.contracts.model.ContentView;
import by.bsuir.kinopotok.contracts.port.CacheStore;
import by.bsuir.kinopotok.contracts.port.CatalogClient;
import by.bsuir.kinopotok.grpc.catalog.CatalogApiGrpc;
import by.bsuir.kinopotok.grpc.catalog.CatalogSummaryReply;
import by.bsuir.kinopotok.grpc.catalog.CatalogSummaryRequest;
import by.bsuir.kinopotok.grpc.catalog.CategoryMessage;
import by.bsuir.kinopotok.grpc.catalog.ContentListReply;
import by.bsuir.kinopotok.grpc.catalog.ContentMessage;
import by.bsuir.kinopotok.grpc.catalog.GetContentRequest;
import by.bsuir.kinopotok.grpc.catalog.ListContentCardsRequest;
import by.bsuir.kinopotok.grpc.catalog.ListContentRequest;
import by.bsuir.kinopotok.grpc.catalog.PublishContentRequest;
import by.bsuir.kinopotok.grpc.catalog.RateContentRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
public class GrpcCatalogClient implements CatalogClient {
    private static final Logger log = LoggerFactory.getLogger(GrpcCatalogClient.class);
    private final CatalogApiGrpc.CatalogApiBlockingStub stub;
    private final GrpcCallExecutor executor;
    private final CacheStore cache;
    private final ObjectMapper objectMapper;
    private final Duration cacheTtl;

    public GrpcCatalogClient(GrpcRuntime runtime, GrpcCallExecutor executor,
                             CacheStore cache, ObjectMapper objectMapper,
                             @Value("${kinopotok.cache.content-ttl:PT5M}") Duration cacheTtl) {
        this.stub = CatalogApiGrpc.newBlockingStub(runtime.channel());
        this.executor = executor;
        this.cache = cache;
        this.objectMapper = objectMapper;
        this.cacheTtl = cacheTtl;
    }

    @Override
    public ContentView getContent(UUID contentId) {
        String key = cacheKey(contentId);
        ContentView cached = cache.get(key).flatMap(this::readCache).orElse(null);
        if (cached != null) {
            log.info("Redis cache hit для contentId={}", contentId);
            return cached;
        }
        log.info("Redis cache miss для contentId={}", contentId);
        ContentView content = call("Catalog/GetContent", () -> map(executor.execute("Catalog/GetContent",
                () -> timed().getContent(GetContentRequest.newBuilder().setContentId(contentId.toString()).build()))));
        writeCache(key, content);
        return content;
    }

    @Override
    public List<ContentView> getContentCards(Collection<UUID> contentIds) {
        List<UUID> ids = List.copyOf(contentIds);
        ContentListReply reply = call("Catalog/ListContentCards", () -> executor.execute("Catalog/ListContentCards",
                () -> timed().listContentCards(ListContentCardsRequest.newBuilder()
                        .addAllContentIds(ids.stream().map(UUID::toString).toList()).build())));
        List<ContentView> result = reply.getItemsList().stream().map(this::map).toList();
        result.forEach(item -> writeCache(cacheKey(item.id()), item));
        return result;
    }

    @Override
    public List<ContentView> listContent(ContentFilter filter, ContentSort sort, int limit, int offset) {
        ContentFilter actualFilter = filter == null ? ContentFilter.empty() : filter;
        ContentSort actualSort = sort == null ? ContentSort.defaults() : sort;
        ListContentRequest.Builder request = ListContentRequest.newBuilder()
                .setSortField(actualSort.field() == null ? "POPULARITY" : actualSort.field())
                .setSortDirection(actualSort.direction() == null ? "DESC" : actualSort.direction())
                .setLimit(limit).setOffset(offset);
        applyFilter(request, actualFilter);
        return call("Catalog/ListContent", () -> executor.execute("Catalog/ListContent",
                () -> timed().listContent(request.build()))).getItemsList().stream().map(this::map).toList();
    }

    @Override
    public ContentView publishContent(UUID contentId) {
        cache.evict(cacheKey(contentId));
        return call("Catalog/PublishContent", () -> map(executor.execute("Catalog/PublishContent",
                () -> timed().publishContent(PublishContentRequest.newBuilder()
                        .setContentId(contentId.toString()).build()))));
    }

    @Override
    public ContentView rateContent(UUID userId, UUID contentId, int score) {
        cache.evict(cacheKey(contentId));
        return call("Catalog/RateContent", () -> map(executor.execute("Catalog/RateContent",
                () -> timed().rateContent(RateContentRequest.newBuilder().setUserId(userId.toString())
                        .setContentId(contentId.toString()).setScore(score).build()))));
    }

    @Override
    public CatalogSummaryView getSummary(ContentFilter filter) {
        ContentFilter actual = filter == null ? ContentFilter.empty() : filter;
        CatalogSummaryRequest.Builder request = CatalogSummaryRequest.newBuilder();
        if (actual.categorySlug() != null) request.setCategorySlug(actual.categorySlug());
        if (actual.minRating() != null) request.setHasMinRating(true).setMinRating(actual.minRating());
        if (actual.yearFrom() != null) request.setHasYearFrom(true).setYearFrom(actual.yearFrom());
        if (actual.yearTo() != null) request.setHasYearTo(true).setYearTo(actual.yearTo());
        CatalogSummaryReply reply = call("Catalog/GetSummary", () -> executor.execute("Catalog/GetSummary",
                () -> timed().getSummary(request.build())));
        return new CatalogSummaryView(reply.getPublishedCount(), reply.getAverageRating(), reply.getTotalPopularity());
    }

    private CatalogApiGrpc.CatalogApiBlockingStub timed() {
        return stub.withDeadlineAfter(executor.timeoutMillis(), TimeUnit.MILLISECONDS);
    }

    private void applyFilter(ListContentRequest.Builder request, ContentFilter filter) {
        if (filter.categorySlug() != null) request.setCategorySlug(filter.categorySlug());
        if (filter.minRating() != null) request.setHasMinRating(true).setMinRating(filter.minRating());
        if (filter.yearFrom() != null) request.setHasYearFrom(true).setYearFrom(filter.yearFrom());
        if (filter.yearTo() != null) request.setHasYearTo(true).setYearTo(filter.yearTo());
    }

    private ContentView map(ContentMessage message) {
        return new ContentView(UUID.fromString(message.getId()), message.getTitle(), message.getType(),
                message.getDescription().isBlank() ? null : message.getDescription(), message.getYear(),
                message.getDurationMin(), message.getAgeRating(), message.getStatus(), message.getAvgRating(),
                message.getPopularity(), message.getPublishedAt().isBlank() ? null : LocalDateTime.parse(message.getPublishedAt()),
                message.getCategoriesList().stream().map(this::map).toList());
    }

    private CategoryView map(CategoryMessage message) {
        return new CategoryView(UUID.fromString(message.getId()), message.getName(), message.getSlug());
    }

    private String cacheKey(UUID id) {
        return "catalog:content:" + id;
    }

    private void writeCache(String key, ContentView content) {
        try {
            cache.put(key, objectMapper.writeValueAsString(content), cacheTtl);
        } catch (JsonProcessingException exception) {
            log.warn("Не удалось записать карточку в Redis cache", exception);
        }
    }

    private java.util.Optional<ContentView> readCache(String value) {
        try {
            return java.util.Optional.of(objectMapper.readValue(value, ContentView.class));
        } catch (JsonProcessingException exception) {
            log.warn("Не удалось прочитать карточку из Redis cache", exception);
            return java.util.Optional.empty();
        }
    }

    private <T> T call(String operation, java.util.function.Supplier<T> supplier) {
        try {
            return supplier.get();
        } catch (StatusRuntimeException exception) {
            if (exception.getStatus().getCode() == Status.Code.NOT_FOUND) {
                throw new NotFoundException(exception.getStatus().getDescription());
            }
            if (exception.getStatus().getCode() == Status.Code.INVALID_ARGUMENT) {
                throw new BusinessRuleException(exception.getStatus().getDescription());
            }
            throw new IllegalStateException("Ошибка gRPC " + operation + ": " + exception.getStatus(), exception);
        }
    }
}
