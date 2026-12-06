package by.bsuir.kinopotok.playback;

import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.runtime.TransactionalEventStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PlaybackRepositoryTest {
    @Test
    void progressUpdatesOneViewingAndCompletionIsEmittedOnce() {
        PlaybackRepository repository = new PlaybackRepository(events());
        UUID user = UUID.randomUUID();
        UUID content = UUID.randomUUID();
        var first = save(repository, user, content, 10, false);
        var completed = save(repository, user, content, 90, true);
        var repeated = save(repository, user, content, 95, true);

        assertThat(completed.row().id()).isEqualTo(first.row().id());
        assertThat(completed.justCompleted()).isTrue();
        assertThat(repeated.justCompleted()).isFalse();
        assertThat(repository.history(user, 10)).hasSize(1);
    }

    private PlaybackRepository.SaveResult save(PlaybackRepository repository, UUID user, UUID content,
                                                int progress, boolean completed) {
        return repository.save(UUID.randomUUID(), user, content, "Film", progress, completed, "WEB",
                LocalDateTime.now().plusDays(1), result -> DomainEvent.of(
                        result.justCompleted() ? "VIEWING_COMPLETED" : "VIEWING_PROGRESS",
                        user, result.row().id(), Map.of("contentId", content.toString())));
    }

    private TransactionalEventStore events() {
        return new TransactionalEventStore(new ObjectMapper().findAndRegisterModules(), "playback");
    }
}
