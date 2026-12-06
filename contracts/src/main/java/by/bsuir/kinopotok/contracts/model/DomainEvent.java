package by.bsuir.kinopotok.contracts.model;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record DomainEvent(
        UUID eventId,
        String type,
        UUID userId,
        UUID aggregateId,
        Instant occurredAt,
        String correlationId,
        Map<String, String> payload
) {
    public static DomainEvent of(String type, UUID userId, UUID aggregateId, Map<String, String> payload) {
        return of(type, userId, aggregateId, "system", payload);
    }

    public static DomainEvent of(String type, UUID userId, UUID aggregateId,
                                 String correlationId, Map<String, String> payload) {
        return new DomainEvent(UUID.randomUUID(), type, userId, aggregateId, Instant.now(),
                correlationId == null || correlationId.isBlank() ? "system" : correlationId, Map.copyOf(payload));
    }
}
