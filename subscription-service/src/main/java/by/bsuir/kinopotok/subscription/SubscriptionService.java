package by.bsuir.kinopotok.subscription;

import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.EntitlementView;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.contracts.model.SubscriptionView;
import by.bsuir.kinopotok.contracts.port.DomainEventPublisher;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Service
public class SubscriptionService {
    private final SubscriptionRepository repository;
    private final DomainEventPublisher eventPublisher;

    public SubscriptionService(SubscriptionRepository repository, DomainEventPublisher eventPublisher) {
        this.repository = repository;
        this.eventPublisher = eventPublisher;
    }

    public SubscriptionView getCurrent(UUID userId) {
        return repository.findCurrent(userId).orElse(null);
    }

    public EntitlementView checkEntitlement(UUID userId) {
        SubscriptionView subscription = getCurrent(userId);
        boolean active = subscription != null
                && "ACTIVE".equals(subscription.status())
                && subscription.endsAt().isAfter(LocalDateTime.now());
        return subscription == null
                ? new EntitlementView(false, null, null, null)
                : new EntitlementView(active, subscription.maxQuality(), subscription.endsAt(), subscription.id());
    }

    public SubscriptionView start(UUID userId, String planCode, boolean autoRenew) {
        SubscriptionView current = getCurrent(userId);
        if (current != null && "ACTIVE".equals(current.status()) && current.endsAt().isAfter(LocalDateTime.now())) {
            throw new BusinessRuleException("У пользователя уже есть активная подписка");
        }
        SubscriptionRepository.Plan plan = repository.findPlan(planCode == null ? "" : planCode.toUpperCase())
                .orElseThrow(() -> new NotFoundException("Тариф не найден: " + planCode));
        SubscriptionView created = repository.create(userId, plan, autoRenew);
        eventPublisher.publish(DomainEvent.of("SUBSCRIPTION_ACTIVATED", userId, created.id(),
                Map.of("planCode", created.planCode(), "endsAt", created.endsAt().toString())));
        return created;
    }

    public SubscriptionView cancel(UUID userId) {
        SubscriptionView current = getCurrent(userId);
        if (current == null || !"ACTIVE".equals(current.status())) {
            throw new BusinessRuleException("Активная подписка для отмены отсутствует");
        }
        SubscriptionView cancelled = repository.cancel(userId, current.id());
        eventPublisher.publish(DomainEvent.of("SUBSCRIPTION_CANCELLED", userId, cancelled.id(),
                Map.of("planCode", cancelled.planCode())));
        return cancelled;
    }
}
