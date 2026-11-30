package by.bsuir.kinopotok.subscription;

import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.EntitlementView;
import by.bsuir.kinopotok.contracts.model.SubscriptionView;
import by.bsuir.kinopotok.grpc.subscription.EntitlementReply;
import by.bsuir.kinopotok.grpc.subscription.StartSubscriptionRequest;
import by.bsuir.kinopotok.grpc.subscription.SubscriptionApiGrpc;
import by.bsuir.kinopotok.grpc.subscription.SubscriptionReply;
import by.bsuir.kinopotok.grpc.subscription.UserRequest;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class SubscriptionGrpcService extends SubscriptionApiGrpc.SubscriptionApiImplBase {
    private final SubscriptionService service;

    public SubscriptionGrpcService(SubscriptionService service) {
        this.service = service;
    }

    @Override
    public void getCurrent(UserRequest request, StreamObserver<SubscriptionReply> observer) {
        execute(observer, () -> toReply(service.getCurrent(UUID.fromString(request.getUserId()))));
    }

    @Override
    public void checkEntitlement(UserRequest request, StreamObserver<EntitlementReply> observer) {
        execute(observer, () -> {
            EntitlementView entitlement = service.checkEntitlement(UUID.fromString(request.getUserId()));
            EntitlementReply.Builder reply = EntitlementReply.newBuilder().setActive(entitlement.active());
            if (entitlement.maxQuality() != null) reply.setMaxQuality(entitlement.maxQuality());
            if (entitlement.expiresAt() != null) reply.setExpiresAt(entitlement.expiresAt().toString());
            if (entitlement.subscriptionId() != null) reply.setSubscriptionId(entitlement.subscriptionId().toString());
            return reply.build();
        });
    }

    @Override
    public void startSubscription(StartSubscriptionRequest request, StreamObserver<SubscriptionReply> observer) {
        execute(observer, () -> toReply(service.start(UUID.fromString(request.getUserId()),
                request.getPlanCode(), request.getAutoRenew())));
    }

    @Override
    public void cancelSubscription(UserRequest request, StreamObserver<SubscriptionReply> observer) {
        execute(observer, () -> toReply(service.cancel(UUID.fromString(request.getUserId()))));
    }

    private SubscriptionReply toReply(SubscriptionView subscription) {
        if (subscription == null) return SubscriptionReply.newBuilder().setExists(false).build();
        return SubscriptionReply.newBuilder().setExists(true).setId(subscription.id().toString())
                .setPlanCode(subscription.planCode()).setPrice(subscription.price().toPlainString())
                .setPeriodDays(subscription.periodDays()).setMaxQuality(subscription.maxQuality())
                .setStatus(subscription.status()).setStartsAt(subscription.startsAt().toString())
                .setEndsAt(subscription.endsAt().toString()).setAutoRenew(subscription.autoRenew()).build();
    }

    private <T> void execute(StreamObserver<T> observer, Operation<T> operation) {
        try {
            observer.onNext(operation.run());
            observer.onCompleted();
        } catch (NotFoundException exception) {
            observer.onError(Status.NOT_FOUND.withDescription(exception.getMessage()).asRuntimeException());
        } catch (BusinessRuleException | IllegalArgumentException exception) {
            observer.onError(Status.INVALID_ARGUMENT.withDescription(exception.getMessage()).asRuntimeException());
        } catch (RuntimeException exception) {
            observer.onError(Status.INTERNAL.withDescription(exception.getMessage()).asRuntimeException());
        }
    }

    @FunctionalInterface
    private interface Operation<T> {
        T run();
    }
}
