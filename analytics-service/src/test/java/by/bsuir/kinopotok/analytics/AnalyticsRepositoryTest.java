package by.bsuir.kinopotok.analytics;

import by.bsuir.kinopotok.contracts.model.DomainEvent;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AnalyticsRepositoryTest {
    @Test
    void paymentIsIncludedInRevenueAndDuplicateEventIsIgnored() {
        AnalyticsRepository repository = new AnalyticsRepository();
        DomainEvent payment = new DomainEvent(
                UUID.randomUUID(),
                "PAYMENT_COMPLETED",
                UUID.randomUUID(),
                UUID.randomUUID(),
                Instant.parse("2099-01-15T10:00:00Z"),
                "analytics-payment-test",
                Map.of("amount", "14.90", "currency", "BYN")
        );

        repository.apply(payment);
        repository.apply(payment);

        var dashboard = repository.dashboard(LocalDate.parse("2099-01-01"), LocalDate.parse("2099-01-31"));
        assertThat(dashboard.revenue()).isEqualByComparingTo(new BigDecimal("14.90"));
    }

    @Test
    void latestRatingAndDistinctViewerAreCountedOnceInsidePeriod() {
        AnalyticsRepository repository = new AnalyticsRepository();
        UUID user = UUID.randomUUID();
        UUID content = UUID.randomUUID();
        Instant time = Instant.parse("2098-02-10T12:00:00Z");

        repository.apply(event("CONTENT_RATED", user, content, time, Map.of(
                "contentId", content.toString(), "score", "4")));
        repository.apply(event("CONTENT_RATED", user, content, time.plusSeconds(5), Map.of(
                "contentId", content.toString(), "score", "10")));
        repository.apply(event("VIEWING_PROGRESS", user, content, time.plusSeconds(10), Map.of(
                "contentId", content.toString())));
        repository.apply(event("VIEWING_COMPLETED", user, content, time.plusSeconds(20), Map.of(
                "contentId", content.toString())));

        var dashboard = repository.dashboard(LocalDate.parse("2098-02-01"), LocalDate.parse("2098-02-28"));
        assertThat(dashboard.uniqueViewers()).isEqualTo(1);
        assertThat(dashboard.viewsCount()).isEqualTo(1);
        assertThat(dashboard.topContent()).singleElement().satisfies(stat -> {
            assertThat(stat.avgRating()).isEqualTo(10.0);
            assertThat(stat.ratingsCount()).isEqualTo(1);
        });
    }

    private DomainEvent event(String type, UUID user, UUID aggregate, Instant time, Map<String, String> payload) {
        return new DomainEvent(UUID.randomUUID(), type, user, aggregate, time, "analytics-test", payload);
    }
}
