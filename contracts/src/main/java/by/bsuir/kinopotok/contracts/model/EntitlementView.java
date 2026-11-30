package by.bsuir.kinopotok.contracts.model;

import java.time.LocalDateTime;
import java.util.UUID;

public record EntitlementView(
        boolean active,
        String maxQuality,
        LocalDateTime expiresAt,
        UUID subscriptionId
) {
}
