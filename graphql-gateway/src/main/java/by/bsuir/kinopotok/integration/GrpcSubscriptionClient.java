package by.bsuir.kinopotok.integration;

import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.EntitlementView;
import by.bsuir.kinopotok.contracts.model.SubscriptionView;
import by.bsuir.kinopotok.contracts.port.SubscriptionClient;
import by.bsuir.kinopotok.grpc.subscription.EntitlementReply;
import by.bsuir.kinopotok.grpc.subscription.StartSubscriptionRequest;
import by.bsuir.kinopotok.grpc.subscription.SubscriptionApiGrpc;
import by.bsuir.kinopotok.grpc.subscription.SubscriptionReply;
import by.bsuir.kinopotok.grpc.subscription.UserRequest;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
public class GrpcSubscriptionClient implements SubscriptionClient {
    private final SubscriptionApiGrpc.SubscriptionApiBlockingStub stub;
    private final GrpcCallExecutor executor;

    public GrpcSubscriptionClient(GrpcRuntime runtime, GrpcCallExecutor executor) {
        this.stub = SubscriptionApiGrpc.newBlockingStub(runtime.channel());
        this.executor = executor;
    }

    @Override
    public EntitlementView checkEntitlement(UUID userId) {
        EntitlementReply reply = call("Subscription/CheckEntitlement", () -> executor.execute(
                "Subscription/CheckEntitlement", () -> timed().checkEntitlement(userRequest(userId))));
        return new EntitlementView(reply.getActive(), blankToNull(reply.getMaxQuality()),
                reply.getExpiresAt().isBlank() ? null : LocalDateTime.parse(reply.getExpiresAt()),
                reply.getSubscriptionId().isBlank() ? null : UUID.fromString(reply.getSubscriptionId()));
    }

    @Override
    public SubscriptionView getCurrent(UUID userId) {
        return map(call("Subscription/GetCurrent", () -> executor.execute("Subscription/GetCurrent",
                () -> timed().getCurrent(userRequest(userId)))));
    }

    @Override
    public SubscriptionView startSubscription(UUID userId, String planCode, boolean autoRenew) {
        return map(call("Subscription/StartSubscription", () -> executor.execute("Subscription/StartSubscription",
                () -> timed().startSubscription(StartSubscriptionRequest.newBuilder().setUserId(userId.toString())
                        .setPlanCode(planCode).setAutoRenew(autoRenew).build()))));
    }

    @Override
    public SubscriptionView cancelSubscription(UUID userId) {
        return map(call("Subscription/CancelSubscription", () -> executor.execute("Subscription/CancelSubscription",
                () -> timed().cancelSubscription(userRequest(userId)))));
    }

    private SubscriptionApiGrpc.SubscriptionApiBlockingStub timed() {
        return stub.withDeadlineAfter(executor.timeoutMillis(), TimeUnit.MILLISECONDS);
    }

    private UserRequest userRequest(UUID userId) {
        return UserRequest.newBuilder().setUserId(userId.toString()).build();
    }

    private SubscriptionView map(SubscriptionReply reply) {
        if (!reply.getExists()) return null;
        return new SubscriptionView(UUID.fromString(reply.getId()), reply.getPlanCode(),
                new BigDecimal(reply.getPrice()), reply.getPeriodDays(), reply.getMaxQuality(), reply.getStatus(),
                LocalDateTime.parse(reply.getStartsAt()), LocalDateTime.parse(reply.getEndsAt()), reply.getAutoRenew());
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private <T> T call(String operation, java.util.function.Supplier<T> supplier) {
        try {
            return supplier.get();
        } catch (StatusRuntimeException exception) {
            if (exception.getStatus().getCode() == Status.Code.NOT_FOUND) {
                throw new NotFoundException(exception.getStatus().getDescription());
            }
            if (exception.getStatus().getCode() == Status.Code.INVALID_ARGUMENT) {
                throw new BusinessRuleException(exception.getStatus().getDescription());
            }
            throw new IllegalStateException("Ошибка gRPC " + operation + ": " + exception.getStatus(), exception);
        }
    }
}
