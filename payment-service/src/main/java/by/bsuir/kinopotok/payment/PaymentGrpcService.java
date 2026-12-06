package by.bsuir.kinopotok.payment;

import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.PaymentView;
import by.bsuir.kinopotok.grpc.payment.ChargeRequest;
import by.bsuir.kinopotok.grpc.payment.GetPaymentRequest;
import by.bsuir.kinopotok.grpc.payment.ListPaymentsRequest;
import by.bsuir.kinopotok.grpc.payment.PaymentApiGrpc;
import by.bsuir.kinopotok.grpc.payment.PaymentListReply;
import by.bsuir.kinopotok.grpc.payment.PaymentReply;
import by.bsuir.kinopotok.runtime.AuthorizationSupport;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class PaymentGrpcService extends PaymentApiGrpc.PaymentApiImplBase {
    private final PaymentService service;

    public PaymentGrpcService(PaymentService service) { this.service = service; }

    @Override public void charge(ChargeRequest request, StreamObserver<PaymentReply> observer) {
        run(observer, () -> {
            UUID userId = UUID.fromString(request.getUserId());
            AuthorizationSupport.requireSubjectOrAdmin(userId);
            return map(service.charge(UUID.fromString(request.getRequestId()), userId,
                    UUID.fromString(request.getSubscriptionId()), new BigDecimal(request.getAmount()),
                    request.getCurrency(), request.getMethod()));
        });
    }

    @Override public void getPayment(GetPaymentRequest request, StreamObserver<PaymentReply> observer) {
        run(observer, () -> {
            PaymentView payment = service.get(UUID.fromString(request.getPaymentId()));
            AuthorizationSupport.requireSubjectOrAdmin(payment.userId());
            return map(payment);
        });
    }

    @Override public void listPayments(ListPaymentsRequest request, StreamObserver<PaymentListReply> observer) {
        run(observer, () -> {
            UUID userId = UUID.fromString(request.getUserId());
            AuthorizationSupport.requireSubjectOrAdmin(userId);
            return PaymentListReply.newBuilder().addAllItems(service.list(userId, request.getLimit()).stream()
                    .map(this::map).toList()).build();
        });
    }

    private PaymentReply map(PaymentView payment) {
        return PaymentReply.newBuilder().setId(payment.id().toString()).setUserId(payment.userId().toString())
                .setSubscriptionId(payment.subscriptionId().toString()).setAmount(payment.amount().toPlainString())
                .setCurrency(payment.currency()).setStatus(payment.status()).setMethod(payment.method())
                .setPaidAt(payment.paidAt() == null ? "" : payment.paidAt().toString()).build();
    }

    private <T> void run(StreamObserver<T> observer, Operation<T> operation) {
        try { observer.onNext(operation.run()); observer.onCompleted(); }
        catch (NotFoundException exception) { observer.onError(Status.NOT_FOUND.withDescription(exception.getMessage()).asRuntimeException()); }
        catch (BusinessRuleException | IllegalArgumentException exception) { observer.onError(Status.INVALID_ARGUMENT.withDescription(exception.getMessage()).asRuntimeException()); }
        catch (io.grpc.StatusRuntimeException exception) { observer.onError(exception); }
        catch (RuntimeException exception) { observer.onError(Status.INTERNAL.withDescription(exception.getMessage()).asRuntimeException()); }
    }

    private interface Operation<T> { T run(); }
}
