package by.bsuir.kinopotok.payment;

import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.DomainEvent;
import by.bsuir.kinopotok.contracts.model.PaymentView;
import by.bsuir.kinopotok.runtime.RequestContext;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class PaymentService {
    private final PaymentRepository repository;

    public PaymentService(PaymentRepository repository) { this.repository = repository; }

    public PaymentView get(UUID id) {
        return repository.byId(id).orElseThrow(() -> new NotFoundException("Платёж не найден: " + id));
    }

    public List<PaymentView> list(UUID userId, int limit) { return repository.byUser(userId, limit); }

    public PaymentView charge(UUID requestId, UUID userId, UUID subscriptionId, BigDecimal amount,
                              String currency, String method) {
        if (amount == null || amount.signum() <= 0) throw new BusinessRuleException("Сумма платежа должна быть положительной");
        if (!"BYN".equals(currency)) throw new BusinessRuleException("Поддерживается валюта BYN");
        String actualMethod = method == null || method.isBlank() ? "CARD" : method;
        PaymentView existing = repository.byRequest(requestId).orElse(null);
        if (existing != null) {
            if (!existing.userId().equals(userId) || !existing.subscriptionId().equals(subscriptionId)
                    || existing.amount().compareTo(amount) != 0 || !existing.currency().equals(currency)
                    || !existing.method().equals(actualMethod)) {
                throw new BusinessRuleException("requestId уже использован для другого платежа");
            }
            return existing;
        }
        return repository.charge(requestId, userId, subscriptionId, amount, currency, actualMethod, payment -> DomainEvent.of(
                "PAYMENT_COMPLETED", userId, payment.id(), RequestContext.current().correlationId(),
                Map.of("subscriptionId", subscriptionId.toString(), "amount", amount.toPlainString(), "currency", currency)));
    }
}
