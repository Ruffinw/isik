package by.bsuir.kinopotok.recommendation;

import by.bsuir.kinopotok.contracts.model.DomainEvent;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RecommendationRepositoryTest {
    @Test
    void realEventsRecalculateRecommendationsAndDuplicateIsIgnored() {
        RecommendationRepository repository = new RecommendationRepository();
        UUID user = UUID.randomUUID();
        UUID content = UUID.randomUUID();
        repository.apply(event("CONTENT_PUBLISHED", null, content, Map.of()));
        repository.apply(event("CONTENT_RATED", user, content,
                Map.of("contentId", content.toString(), "score", "9")));
        repository.apply(event("SUBSCRIPTION_ACTIVATED", user, UUID.randomUUID(),
                Map.of("planCode", "PREMIUM", "endsAt", "2099-12-31T23:59:59")));

        double beforePayment = repository.find(user, 10).get(0).score();
        DomainEvent payment = event("PAYMENT_COMPLETED", user, UUID.randomUUID(),
                Map.of("amount", "29.90", "currency", "BYN"));
        assertThat(repository.apply(payment)).isTrue();
        double afterPayment = repository.find(user, 10).get(0).score();
        assertThat(afterPayment).isGreaterThan(beforePayment);
        assertThat(repository.apply(payment)).isFalse();
        assertThat(repository.find(user, 10).get(0).score()).isEqualTo(afterPayment);
    }

    private DomainEvent event(String type, UUID user, UUID aggregate, Map<String, String> payload) {
        return new DomainEvent(UUID.randomUUID(), type, user, aggregate, Instant.now(),
                "recommendation-test", payload);
    }
}
