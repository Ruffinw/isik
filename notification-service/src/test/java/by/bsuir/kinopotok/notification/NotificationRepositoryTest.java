package by.bsuir.kinopotok.notification;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationRepositoryTest {
    @Test
    void repeatedKafkaDeliveryDoesNotCreateDuplicateNotification() {
        NotificationRepository repository = new NotificationRepository();
        UUID eventId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        var target = new NotificationRepository.Target(userId, "CONTENT_PUBLISHED", "Новая премьера", "Фильм");

        assertThat(repository.applyEvent(eventId, List.of(target))).isTrue();
        assertThat(repository.applyEvent(eventId, List.of(target))).isFalse();
        assertThat(repository.find(userId, false)).hasSize(1);
    }
}
