package by.bsuir.kinopotok.contracts.port;

import by.bsuir.kinopotok.contracts.model.EntitlementView;
import by.bsuir.kinopotok.contracts.model.SubscriptionView;
import by.bsuir.kinopotok.contracts.model.PlanView;

import java.util.List;

import java.util.UUID;

public interface SubscriptionClient {
    EntitlementView checkEntitlement(UUID userId);

    SubscriptionView getCurrent(UUID userId);

    List<PlanView> listPlans();

    SubscriptionView startSubscription(UUID userId, String planCode, boolean autoRenew,
                                       String paymentMethod, UUID requestId);

    SubscriptionView renewSubscription(UUID userId, String paymentMethod, UUID requestId);

    SubscriptionView cancelSubscription(UUID userId, UUID requestId);
}
