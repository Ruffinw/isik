package by.bsuir.kinopotok.catalog;

import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.contracts.model.ContentUpsert;
import by.bsuir.kinopotok.runtime.TransactionalEventStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CatalogRepositoryTest {
    @Test
    void repeatedRatingDoesNotIncreasePopularityTwiceAndTenFits() {
        CatalogRepository repository = new CatalogRepository(events());
        UUID user = UUID.randomUUID();
        UUID content = UUID.fromString("11111111-1111-1111-1111-111111111111");
        int before = repository.findById(content).orElseThrow().popularity();

        repository.saveRating(user, content, 10, UUID.randomUUID(), value ->
                DomainEvent.of("CONTENT_RATED", user, content, Map.of("score", "10")));
        repository.saveRating(user, content, 10, UUID.randomUUID(), value ->
                DomainEvent.of("CONTENT_RATED", user, content, Map.of("score", "10")));

        var after = repository.findById(content).orElseThrow();
        assertThat(after.avgRating()).isEqualTo(10.0);
        assertThat(after.popularity()).isEqualTo(before + 1);
    }

    @Test
    void aggregateAndOutboxAreCommittedOrRolledBackTogether() {
        CatalogRepository repository = new CatalogRepository(events());
        UUID contentId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();
        ContentUpsert input = new ContentUpsert(contentId, "Atomic film", "MOVIE", "test",
                2026, 90, "12+", "DRAFT", List.of());

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> repository.upsert(input, requestId, value -> {
            throw new IllegalStateException("forced event failure");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(repository.findById(contentId)).isEmpty();
        assertThat(repository.operation(requestId)).isEmpty();

        UUID successfulRequest = UUID.randomUUID();
        DomainEvent event = DomainEvent.of("CONTENT_UPSERTED", null, contentId, Map.of("title", "Atomic film"));
        repository.upsert(input, successfulRequest, value -> event);
        assertThat(repository.findById(contentId)).isPresent();
        assertThat(outboxContains(event.eventId())).isTrue();
    }

    @Test
    void repositoryRestartDoesNotOverwriteExistingSeededContent() {
        CatalogRepository repository = new CatalogRepository(events());
        UUID contentId = UUID.fromString("11111111-1111-1111-1111-111111111114");
        ContentUpsert changed = new ContentUpsert(contentId, "Сохранённое изменение", "MOVIE", "persist",
                2026, 96, "16+", "DRAFT", List.of());
        repository.upsert(changed, UUID.randomUUID(), value ->
                DomainEvent.of("CONTENT_UPSERTED", null, contentId, Map.of("title", value.title())));

        CatalogRepository restarted = new CatalogRepository(events());
        assertThat(restarted.findById(contentId).orElseThrow().title()).isEqualTo("Сохранённое изменение");
    }

    private boolean outboxContains(UUID eventId) {
        try (var connection = by.bsuir.kinopotok.contracts.DatabaseSupport.open("catalog");
             var statement = connection.prepareStatement("SELECT 1 FROM outbox_events WHERE event_id=?")) {
            statement.setObject(1, eventId);
            try (var row = statement.executeQuery()) { return row.next(); }
        } catch (java.sql.SQLException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private TransactionalEventStore events() {
        return new TransactionalEventStore(new ObjectMapper().findAndRegisterModules(), "catalog");
    }
}
