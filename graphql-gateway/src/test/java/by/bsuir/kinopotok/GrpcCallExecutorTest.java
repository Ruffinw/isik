package by.bsuir.kinopotok;

import by.bsuir.kinopotok.integration.GrpcCallExecutor;
import io.grpc.Status;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GrpcCallExecutorTest {
    @Test
    void retriesTemporaryGrpcFailuresWithinConfiguredLimit() {
        GrpcCallExecutor executor = new GrpcCallExecutor(Duration.ofMillis(100), 3, Duration.ZERO);
        AtomicInteger attempts = new AtomicInteger();

        String result = executor.read("test", () -> {
            if (attempts.incrementAndGet() < 3) throw Status.UNAVAILABLE.asRuntimeException();
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(attempts).hasValue(3);
    }

    @Test
    void retriesOnlyMutationThatCarriesIdempotencyKey() {
        GrpcCallExecutor executor = new GrpcCallExecutor(Duration.ofMillis(100), 3, Duration.ZERO);
        AtomicInteger idempotentAttempts = new AtomicInteger();
        UUID requestId = UUID.randomUUID();
        String result = executor.idempotentMutation("safe-command", requestId, () -> {
            if (idempotentAttempts.incrementAndGet() == 1) throw Status.DEADLINE_EXCEEDED.asRuntimeException();
            return "ok";
        });
        assertThat(result).isEqualTo("ok");
        assertThat(idempotentAttempts).hasValue(2);

        AtomicInteger unsafeAttempts = new AtomicInteger();
        assertThatThrownBy(() -> executor.mutation("unsafe-command", () -> {
            unsafeAttempts.incrementAndGet();
            throw Status.UNAVAILABLE.asRuntimeException();
        })).isInstanceOf(io.grpc.StatusRuntimeException.class);
        assertThat(unsafeAttempts).hasValue(1);
    }
}
