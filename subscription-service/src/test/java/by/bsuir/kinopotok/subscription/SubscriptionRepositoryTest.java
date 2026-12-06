package by.bsuir.kinopotok.subscription;

import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.model.SubscriptionView;
import by.bsuir.kinopotok.runtime.TransactionalEventStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

class SubscriptionRepositoryTest {
    @Test
    void concurrentStartsCreateOnlyOneReservation() throws Exception {
        SubscriptionRepository repository = new SubscriptionRepository(events());
        UUID user = UUID.randomUUID();
        var plan = repository.plan("BASIC").orElseThrow();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch gate = new CountDownLatch(1);
        Callable<Object> task = () -> {
            gate.await();
            try {
                return repository.reserve(UUID.randomUUID(), user, plan, true);
            } catch (BusinessRuleException exception) {
                return exception;
            }
        };
        Future<Object> first = pool.submit(task);
        Future<Object> second = pool.submit(task);
        gate.countDown();
        Object left = first.get();
        Object right = second.get();
        pool.shutdownNow();

        assertThat(List.of(left, right).stream().filter(SubscriptionView.class::isInstance).count()).isEqualTo(1);
        assertThat(List.of(left, right).stream().filter(BusinessRuleException.class::isInstance).count()).isEqualTo(1);
    }

    @Test
    void concurrentRetryWithSameRequestReturnsSameReservation() throws Exception {
        SubscriptionRepository repository = new SubscriptionRepository(events());
        UUID user = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();
        var plan = repository.plan("PREMIUM").orElseThrow();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch gate = new CountDownLatch(1);
        Callable<SubscriptionView> task = () -> {
            gate.await();
            return repository.reserve(requestId, user, plan, true);
        };
        Future<SubscriptionView> first = pool.submit(task);
        Future<SubscriptionView> second = pool.submit(task);
        gate.countDown();
        SubscriptionView left = first.get();
        SubscriptionView right = second.get();
        pool.shutdownNow();

        assertThat(left.id()).isEqualTo(right.id());
    }

    private TransactionalEventStore events() {
        return new TransactionalEventStore(new ObjectMapper().findAndRegisterModules(), "subscription");
    }
}
