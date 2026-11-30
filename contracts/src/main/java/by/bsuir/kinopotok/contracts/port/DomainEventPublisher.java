package by.bsuir.kinopotok.contracts.port;

import by.bsuir.kinopotok.contracts.model.DomainEvent;

public interface DomainEventPublisher {
    void publish(DomainEvent event);
}
