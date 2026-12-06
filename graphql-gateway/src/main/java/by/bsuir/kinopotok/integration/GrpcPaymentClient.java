package by.bsuir.kinopotok.integration;

import by.bsuir.kinopotok.contracts.model.PaymentView;
import by.bsuir.kinopotok.contracts.port.PaymentClient;
import by.bsuir.kinopotok.grpc.payment.ChargeRequest;
import by.bsuir.kinopotok.grpc.payment.GetPaymentRequest;
import by.bsuir.kinopotok.grpc.payment.ListPaymentsRequest;
import by.bsuir.kinopotok.grpc.payment.PaymentApiGrpc;
import by.bsuir.kinopotok.grpc.payment.PaymentReply;
import by.bsuir.kinopotok.runtime.GrpcChannelFactory;
import io.grpc.StatusRuntimeException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Component
public class GrpcPaymentClient implements PaymentClient {
    private final PaymentApiGrpc.PaymentApiBlockingStub stub;
    private final GrpcCallExecutor calls;

    public GrpcPaymentClient(GrpcChannelFactory factory, GrpcCallExecutor calls,
                             @Value("${kinopotok.services.payment.host}") String host,
                             @Value("${kinopotok.services.payment.port}") int port) {
        this.stub = PaymentApiGrpc.newBlockingStub(factory.create(host, port));
        this.calls = calls;
    }

    @Override public PaymentView charge(UUID requestId, UUID userId, UUID subscriptionId, BigDecimal amount,
                                         String currency, String method) {
        ChargeRequest request = ChargeRequest.newBuilder().setRequestId(requestId.toString()).setUserId(userId.toString())
                .setSubscriptionId(subscriptionId.toString()).setAmount(amount.toPlainString()).setCurrency(currency)
                .setMethod(method == null ? "CARD" : method).build();
        return map(call("Payment/Charge", () -> calls.idempotentMutation("Payment/Charge", requestId,
                () -> timed().charge(request))));
    }

    @Override public PaymentView getPayment(UUID id) {
        return map(call("Payment/Get", () -> calls.read("Payment/Get",
                () -> timed().getPayment(GetPaymentRequest.newBuilder().setPaymentId(id.toString()).build()))));
    }

    @Override public List<PaymentView> listPayments(UUID userId, int limit) {
        return call("Payment/List", () -> calls.read("Payment/List", () -> timed().listPayments(
                ListPaymentsRequest.newBuilder().setUserId(userId.toString()).setLimit(limit).build())))
                .getItemsList().stream().map(this::map).toList();
    }

    private PaymentView map(PaymentReply payment) {
        return new PaymentView(UUID.fromString(payment.getId()), UUID.fromString(payment.getUserId()),
                UUID.fromString(payment.getSubscriptionId()), new BigDecimal(payment.getAmount()),
                payment.getCurrency(), payment.getStatus(), payment.getMethod(),
                payment.getPaidAt().isBlank() ? null : LocalDateTime.parse(payment.getPaidAt()));
    }

    private PaymentApiGrpc.PaymentApiBlockingStub timed() {
        return stub.withDeadlineAfter(calls.timeoutMillis(), TimeUnit.MILLISECONDS);
    }

    private <T> T call(String operation, Supplier<T> action) {
        try { return action.get(); } catch (StatusRuntimeException exception) { throw GrpcErrors.map(operation, exception); }
    }
}
