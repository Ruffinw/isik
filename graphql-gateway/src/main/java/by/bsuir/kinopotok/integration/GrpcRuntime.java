package by.bsuir.kinopotok.integration;

import by.bsuir.kinopotok.catalog.CatalogGrpcService;
import by.bsuir.kinopotok.subscription.SubscriptionGrpcService;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

@Component
public class GrpcRuntime {
    private static final Logger log = LoggerFactory.getLogger(GrpcRuntime.class);
    private final Server server;
    private final ManagedChannel channel;

    public GrpcRuntime(CatalogGrpcService catalogService,
                       SubscriptionGrpcService subscriptionService,
                       @Value("${kinopotok.grpc.port:9090}") int configuredPort) {
        try {
            this.server = ServerBuilder.forPort(configuredPort)
                    .intercept(new GrpcServerLoggingInterceptor())
                    .addService(catalogService)
                    .addService(subscriptionService)
                    .build()
                    .start();
            this.channel = ManagedChannelBuilder.forAddress("127.0.0.1", server.getPort())
                    .usePlaintext()
                    .intercept(new GrpcClientLoggingInterceptor())
                    .build();
            log.info("gRPC runtime запущен на порту {}", server.getPort());
        } catch (IOException exception) {
            throw new IllegalStateException("Не удалось запустить gRPC server", exception);
        }
    }

    public ManagedChannel channel() {
        return channel;
    }

    public int port() {
        return server.getPort();
    }

    @PreDestroy
    public void stop() throws InterruptedException {
        channel.shutdown().awaitTermination(3, TimeUnit.SECONDS);
        server.shutdown().awaitTermination(3, TimeUnit.SECONDS);
    }
}
