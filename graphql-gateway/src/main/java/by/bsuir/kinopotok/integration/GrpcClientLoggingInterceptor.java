package by.bsuir.kinopotok.integration;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.MethodDescriptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GrpcClientLoggingInterceptor implements ClientInterceptor {
    private static final Logger log = LoggerFactory.getLogger(GrpcClientLoggingInterceptor.class);

    @Override
    public <ReqT, RespT> ClientCall<ReqT, RespT> interceptCall(
            MethodDescriptor<ReqT, RespT> method, CallOptions callOptions, Channel next) {
        log.info("gRPC client вызывает {}", method.getFullMethodName());
        return next.newCall(method, callOptions);
    }
}
