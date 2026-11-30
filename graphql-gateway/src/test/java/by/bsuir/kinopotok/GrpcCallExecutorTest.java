package by.bsuir.kinopotok;

import by.bsuir.kinopotok.integration.GrpcCallExecutor;
import io.grpc.Status;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class GrpcCallExecutorTest {
    @Test
    void retriesTemporaryGrpcFailuresWithinConfiguredLimit() {
        GrpcCallExecutor executor = new GrpcCallExecutor(Duration.ofMillis(100), 3, Duration.ZERO);
        AtomicInteger attempts = new AtomicInteger();

        String result = executor.execute("test", () -> {
            if (attempts.incrementAndGet() < 3) throw Status.UNAVAILABLE.asRuntimeException();
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(attempts).hasValue(3);
    }
}
