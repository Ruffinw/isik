package by.bsuir.kinopotok.contracts.port;

import by.bsuir.kinopotok.contracts.model.PaymentView;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.List;

public interface PaymentClient {
    PaymentView charge(UUID requestId, UUID userId, UUID subscriptionId,
                       BigDecimal amount, String currency, String method);
    PaymentView getPayment(UUID id);
    List<PaymentView> listPayments(UUID userId, int limit);
}
