package by.bsuir.kinopotok.runtime;

import io.grpc.BindableService;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.ServerInterceptors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "kinopotok.grpc.server.enabled", havingValue = "true", matchIfMissing = true)
public class GrpcServerLifecycle implements SmartLifecycle {
    private static final Logger log = LoggerFactory.getLogger(GrpcServerLifecycle.class);
    private final List<BindableService> services;
    private final int port;
    private final String secret;
    private volatile Server server;

    public GrpcServerLifecycle(List<BindableService> services,
                               @Value("${kinopotok.grpc.port}") int port,
                               @Value("${KINOPOTOK_INTERNAL_SECRET:${kinopotok.internal-secret:}}") String secret) {
        this.services = services;
        this.port = port;
        this.secret = secret;
    }

    @Override public void start() {
        if (server != null) return;
        try {
            ServerBuilder<?> builder = ServerBuilder.forPort(port);
            services.forEach(service -> builder.addService(ServerInterceptors.intercept(
                    service, GrpcContextInterceptors.server(secret))));
            server = builder.build().start();
            log.info("Самостоятельный gRPC-сервис запущен на порту {}, handlers={}", port, services.size());
        } catch (Exception exception) {
            throw new IllegalStateException("Не удалось запустить gRPC-сервис на порту " + port, exception);
        }
    }

    @Override public void stop() {
        if (server == null) return;
        try { server.shutdown().awaitTermination(5, TimeUnit.SECONDS); }
        catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
        finally { server = null; }
    }

    @Override public boolean isRunning() { return server != null && !server.isShutdown(); }
}
