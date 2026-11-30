package by.bsuir.kinopotok.integration;

import io.grpc.ForwardingServerCallListener;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GrpcServerLoggingInterceptor implements ServerInterceptor {
    private static final Logger log = LoggerFactory.getLogger(GrpcServerLoggingInterceptor.class);

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call, Metadata headers, ServerCallHandler<ReqT, RespT> next) {
        long started = System.nanoTime();
        String method = call.getMethodDescriptor().getFullMethodName();
        log.info("gRPC server принимает вызов {}", method);
        return new ForwardingServerCallListener.SimpleForwardingServerCallListener<>(next.startCall(call, headers)) {
            @Override
            public void onComplete() {
                log.info("gRPC server завершил {} за {} мс", method, (System.nanoTime() - started) / 1_000_000);
                super.onComplete();
            }

            @Override
            public void onCancel() {
                log.warn("gRPC server: вызов {} отменён", method);
                super.onCancel();
            }
        };
    }
}
