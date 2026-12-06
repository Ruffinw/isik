package by.bsuir.kinopotok.runtime;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class GrpcChannelFactory {
    private final String secret;

    public GrpcChannelFactory(@Value("${KINOPOTOK_INTERNAL_SECRET:${kinopotok.internal-secret:}}") String secret) {
        this.secret = secret;
    }

    public ManagedChannel create(String host, int port) {
        return ManagedChannelBuilder.forAddress(host, port).usePlaintext()
                .intercept(GrpcContextInterceptors.client(secret)).build();
    }
}
