package by.bsuir.kinopotok.payment;

import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.runtime.TransactionalEventStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentServiceTest {
    @Test
    void chargeIsIdempotentAndRejectsKeyReuseForDifferentCommand() {
        PaymentService service = new PaymentService(new PaymentRepository(new TransactionalEventStore(
                new ObjectMapper().findAndRegisterModules(), "payment")));
        UUID requestId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();

        var first = service.charge(requestId, userId, subscriptionId, new BigDecimal("29.90"), "BYN", "CARD");
        var repeated = service.charge(requestId, userId, subscriptionId, new BigDecimal("29.90"), "BYN", "CARD");
        assertThat(repeated.id()).isEqualTo(first.id());

        assertThatThrownBy(() -> service.charge(requestId, userId, subscriptionId,
                new BigDecimal("14.90"), "BYN", "CARD"))
                .isInstanceOf(BusinessRuleException.class);
    }
}
