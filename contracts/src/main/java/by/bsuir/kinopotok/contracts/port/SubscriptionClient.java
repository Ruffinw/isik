package by.bsuir.kinopotok.contracts.port;

import by.bsuir.kinopotok.contracts.model.EntitlementView;
import by.bsuir.kinopotok.contracts.model.SubscriptionView;

import java.util.UUID;

public interface SubscriptionClient {
    EntitlementView checkEntitlement(UUID userId);

    SubscriptionView getCurrent(UUID userId);

    SubscriptionView startSubscription(UUID userId, String planCode, boolean autoRenew);

    SubscriptionView cancelSubscription(UUID userId);
}
