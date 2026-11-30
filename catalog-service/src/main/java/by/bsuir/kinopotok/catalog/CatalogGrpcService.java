package by.bsuir.kinopotok.catalog;

import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.CatalogSummaryView;
import by.bsuir.kinopotok.contracts.model.CategoryView;
import by.bsuir.kinopotok.contracts.model.ContentFilter;
import by.bsuir.kinopotok.contracts.model.ContentSort;
import by.bsuir.kinopotok.contracts.model.ContentView;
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
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class CatalogGrpcService extends CatalogApiGrpc.CatalogApiImplBase {
    private final CatalogService catalogService;

    public CatalogGrpcService(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @Override
    public void getContent(GetContentRequest request, StreamObserver<ContentMessage> observer) {
        execute(observer, () -> toMessage(catalogService.getContent(UUID.fromString(request.getContentId()))));
    }

    @Override
    public void listContentCards(ListContentCardsRequest request, StreamObserver<ContentListReply> observer) {
        execute(observer, () -> ContentListReply.newBuilder().addAllItems(request.getContentIdsList().stream()
                .map(UUID::fromString).map(catalogService::getContent).map(this::toMessage).toList()).build());
    }

    @Override
    public void listContent(ListContentRequest request, StreamObserver<ContentListReply> observer) {
        execute(observer, () -> ContentListReply.newBuilder().addAllItems(catalogService.listContent(
                filter(request), new ContentSort(request.getSortField(), request.getSortDirection()),
                request.getLimit(), request.getOffset()).stream().map(this::toMessage).toList()).build());
    }

    @Override
    public void publishContent(PublishContentRequest request, StreamObserver<ContentMessage> observer) {
        execute(observer, () -> toMessage(catalogService.publishContent(UUID.fromString(request.getContentId()))));
    }

    @Override
    public void rateContent(RateContentRequest request, StreamObserver<ContentMessage> observer) {
        execute(observer, () -> toMessage(catalogService.rateContent(UUID.fromString(request.getUserId()),
                UUID.fromString(request.getContentId()), request.getScore())));
    }

    @Override
    public void getSummary(CatalogSummaryRequest request, StreamObserver<CatalogSummaryReply> observer) {
        execute(observer, () -> {
            CatalogSummaryView summary = catalogService.getSummary(new ContentFilter(
                    blankToNull(request.getCategorySlug()),
                    request.getHasMinRating() ? request.getMinRating() : null,
                    request.getHasYearFrom() ? request.getYearFrom() : null,
                    request.getHasYearTo() ? request.getYearTo() : null));
            return CatalogSummaryReply.newBuilder().setPublishedCount(summary.publishedCount())
                    .setAverageRating(summary.averageRating())
                    .setTotalPopularity(summary.totalPopularity()).build();
        });
    }

    private ContentFilter filter(ListContentRequest request) {
        return new ContentFilter(blankToNull(request.getCategorySlug()),
                request.getHasMinRating() ? request.getMinRating() : null,
                request.getHasYearFrom() ? request.getYearFrom() : null,
                request.getHasYearTo() ? request.getYearTo() : null);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private ContentMessage toMessage(ContentView content) {
        ContentMessage.Builder builder = ContentMessage.newBuilder()
                .setId(content.id().toString()).setTitle(content.title()).setType(content.type())
                .setDescription(content.description() == null ? "" : content.description())
                .setYear(content.year()).setDurationMin(content.durationMin()).setAgeRating(content.ageRating())
                .setStatus(content.status()).setAvgRating(content.avgRating()).setPopularity(content.popularity())
                .setPublishedAt(content.publishedAt() == null ? "" : content.publishedAt().toString());
        for (CategoryView category : content.categories()) {
            builder.addCategories(CategoryMessage.newBuilder().setId(category.id().toString())
                    .setName(category.name()).setSlug(category.slug()).build());
        }
        return builder.build();
    }

    private <T> void execute(StreamObserver<T> observer, Operation<T> operation) {
        try {
            observer.onNext(operation.run());
            observer.onCompleted();
        } catch (NotFoundException exception) {
            observer.onError(Status.NOT_FOUND.withDescription(exception.getMessage()).asRuntimeException());
        } catch (BusinessRuleException | IllegalArgumentException exception) {
            observer.onError(Status.INVALID_ARGUMENT.withDescription(exception.getMessage()).asRuntimeException());
        } catch (RuntimeException exception) {
            observer.onError(Status.INTERNAL.withDescription(exception.getMessage()).asRuntimeException());
        }
    }

    @FunctionalInterface
    private interface Operation<T> {
        T run();
    }
}
