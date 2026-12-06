package by.bsuir.kinopotok.contracts.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record PaymentView(
        UUID id,
        UUID userId,
        UUID subscriptionId,
        BigDecimal amount,
        String currency,
        String status,
        String method,
        LocalDateTime paidAt
) {
}
