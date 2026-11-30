package by.bsuir.kinopotok.contracts.model;

import java.time.LocalDateTime;
import java.util.UUID;

public record NotificationView(
        UUID id,
        String type,
        String title,
        String body,
        boolean read,
        LocalDateTime createdAt
) {
}
