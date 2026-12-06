package by.bsuir.kinopotok.subscription;

import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.contracts.model.EntitlementView;
import by.bsuir.kinopotok.contracts.model.PaymentView;
import by.bsuir.kinopotok.contracts.model.PlanView;
import by.bsuir.kinopotok.contracts.model.SubscriptionView;
import by.bsuir.kinopotok.contracts.port.PaymentClient;
import by.bsuir.kinopotok.runtime.RequestContext;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class SubscriptionService {
    private final SubscriptionRepository repository;
    private final PaymentClient payments;

    public SubscriptionService(SubscriptionRepository repository, PaymentClient payments) {
        this.repository = repository;
        this.payments = payments;
    }

    public List<PlanView> plans() { return repository.plans(); }
    public SubscriptionView current(UUID userId) { return repository.current(userId).orElse(null); }

    public EntitlementView entitlement(UUID userId) {
        SubscriptionView subscription = current(userId);
        boolean active = subscription != null
                && List.of("ACTIVE", "CANCEL_AT_PERIOD_END").contains(subscription.status())
                && subscription.endsAt().isAfter(LocalDateTime.now());
        return subscription == null ? new EntitlementView(false, null, null, null)
                : new EntitlementView(active, subscription.maxQuality(), subscription.endsAt(), subscription.id());
    }

    public SubscriptionView start(UUID requestId, UUID userId, String planCode, boolean autoRenew, String method) {
        Optional<UUID> completed = repository.operation(requestId);
        if (completed.isPresent()) {
            SubscriptionView existing = repository.byId(completed.get()).orElseThrow();
            if (!"PENDING".equals(existing.status())) return existing;
        }
        PlanView plan = repository.plan(planCode == null ? "" : planCode)
                .orElseThrow(() -> new NotFoundException("Тариф не найден: " + planCode));
        SubscriptionView pending = completed.isPresent() ? repository.byId(completed.get()).orElseThrow()
                : repository.reserve(requestId, userId, plan, autoRenew);
        PaymentView payment = payments.charge(requestId, userId, pending.id(), pending.price(), pending.currency(), method);
        return repository.activate(pending.id(), payment.id(), active -> DomainEvent.of(
                "SUBSCRIPTION_ACTIVATED", userId, active.id(), RequestContext.current().correlationId(),
                Map.of("planCode", active.planCode(), "paymentId", payment.id().toString(),
                        "endsAt", active.endsAt().toString())));
    }

    public SubscriptionView renew(UUID requestId, UUID userId, String method) {
        Optional<UUID> completed = repository.operation(requestId);
        if (completed.isPresent()) return repository.byId(completed.get()).orElseThrow();
        SubscriptionView current = current(userId);
        if (current == null || !entitlement(userId).active()) throw new BusinessRuleException("Нет подписки для продления");
        PaymentView payment = payments.charge(requestId, userId, current.id(), current.price(), current.currency(), method);
        return repository.renew(requestId, userId, payment.id(), renewed -> DomainEvent.of(
                "SUBSCRIPTION_RENEWED", userId, renewed.id(), RequestContext.current().correlationId(),
                Map.of("planCode", renewed.planCode(), "paymentId", payment.id().toString(),
                        "endsAt", renewed.endsAt().toString())));
    }

    public SubscriptionView cancel(UUID requestId, UUID userId) {
        Optional<UUID> completed = repository.operation(requestId);
        if (completed.isPresent()) return repository.byId(completed.get()).orElseThrow();
        return repository.cancel(requestId, userId, cancelled -> DomainEvent.of(
                "SUBSCRIPTION_CANCELLED", userId, cancelled.id(), RequestContext.current().correlationId(),
                Map.of("planCode", cancelled.planCode(), "accessUntil", cancelled.endsAt().toString())));
    }
}
