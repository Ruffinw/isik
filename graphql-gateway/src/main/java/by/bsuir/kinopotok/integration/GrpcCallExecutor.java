package by.bsuir.kinopotok.integration;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Set;
import java.util.function.Supplier;

@Component
public class GrpcCallExecutor {
    private static final Logger log = LoggerFactory.getLogger(GrpcCallExecutor.class);
    private static final Set<Status.Code> RETRYABLE = Set.of(
            Status.Code.UNAVAILABLE, Status.Code.DEADLINE_EXCEEDED, Status.Code.RESOURCE_EXHAUSTED);
    private final Duration timeout;
    private final int maxAttempts;
    private final Duration backoff;

    public GrpcCallExecutor(@Value("${kinopotok.grpc.timeout:PT0.8S}") Duration timeout,
                            @Value("${kinopotok.grpc.max-attempts:3}") int maxAttempts,
                            @Value("${kinopotok.grpc.retry-backoff:PT0.1S}") Duration backoff) {
        this.timeout = timeout;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.backoff = backoff;
    }

    public long timeoutMillis() {
        return timeout.toMillis();
    }

    public <T> T read(String operation, Supplier<T> call) {
        return retry(operation, call);
    }

    public <T> T idempotentMutation(String operation, java.util.UUID requestId, Supplier<T> call) {
        if (requestId == null) throw new IllegalArgumentException("Для повторяемой Mutation обязателен requestId");
        return retry(operation + " requestId=" + requestId, call);
    }

    public <T> T mutation(String operation, Supplier<T> call) {
        return call.get();
    }

    private <T> T retry(String operation, Supplier<T> call) {
        StatusRuntimeException last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                T result = call.get();
                if (attempt > 1) log.info("gRPC {} выполнен после {} попыток", operation, attempt);
                return result;
            } catch (StatusRuntimeException exception) {
                last = exception;
                if (!RETRYABLE.contains(exception.getStatus().getCode()) || attempt == maxAttempts) throw exception;
                log.warn("Временная ошибка gRPC {}: {}, повтор {}/{}", operation,
                        exception.getStatus().getCode(), attempt, maxAttempts);
                try {
                    Thread.sleep(backoff.toMillis() * attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw exception;
                }
            }
        }
        throw last;
    }
}
