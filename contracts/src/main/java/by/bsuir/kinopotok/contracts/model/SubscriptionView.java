package by.bsuir.kinopotok.contracts.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record SubscriptionView(
        UUID id,
        String planCode,
        BigDecimal price,
        int periodDays,
        String maxQuality,
        String status,
        LocalDateTime startsAt,
        LocalDateTime endsAt,
        boolean autoRenew
) {
}
