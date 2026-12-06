package by.bsuir.kinopotok.runtime;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.Context;
import io.grpc.Contexts;
import io.grpc.ForwardingClientCall;
import io.grpc.ForwardingClientCallListener;
import io.grpc.ForwardingServerCallListener;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import org.slf4j.MDC;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public final class GrpcContextInterceptors {
    private static final Logger log = LoggerFactory.getLogger(GrpcContextInterceptors.class);
    private static final Metadata.Key<String> CORRELATION = key("x-correlation-id");
    private static final Metadata.Key<String> USER = key("x-user-id");
    private static final Metadata.Key<String> ROLES = key("x-user-roles");
    private static final Metadata.Key<String> TIMESTAMP = key("x-request-timestamp");
    private static final Metadata.Key<String> SIGNATURE = key("x-internal-signature");

    private GrpcContextInterceptors() {}

    public static ServerInterceptor server(String secret) {
        InternalSigner signer = new InternalSigner(secret);
        return new ServerInterceptor() {
            @Override
            public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
                    ServerCall<ReqT, RespT> call, Metadata headers, ServerCallHandler<ReqT, RespT> next) {
                String correlation = value(headers, CORRELATION, UUID.randomUUID().toString());
                String user = value(headers, USER, "");
                String roles = value(headers, ROLES, "");
                String timestamp = value(headers, TIMESTAMP, "0");
                String signed = correlation + "\n" + user + "\n" + roles + "\n" + timestamp;
                try {
                    long sentAt = Long.parseLong(timestamp);
                    if (Math.abs(Instant.now().getEpochSecond() - sentAt) > 300
                            || !signer.verify(signed, headers.get(SIGNATURE))) {
                        call.close(Status.UNAUTHENTICATED.withDescription("Недействительная подпись внутреннего вызова"),
                                new Metadata());
                        return new ServerCall.Listener<>() {};
                    }
                } catch (RuntimeException exception) {
                    call.close(Status.UNAUTHENTICATED.withDescription("Некорректный контекст внутреннего вызова"),
                            new Metadata());
                    return new ServerCall.Listener<>() {};
                }
                UUID userId = user.isBlank() ? null : UUID.fromString(user);
                Set<String> roleSet = roles.isBlank() ? Set.of("SERVICE") : Set.of(roles.split(","));
                RequestContext requestContext = new RequestContext(correlation, userId, roleSet);
                Context context = Context.current().withValue(RequestContext.KEY, requestContext);
                ServerCall.Listener<ReqT> delegate = Contexts.interceptCall(context, call, headers, next);
                withMdc(correlation, () -> log.info("gRPC inbound method={} correlationId={} userId={}",
                        call.getMethodDescriptor().getFullMethodName(), correlation, user));
                return new ForwardingServerCallListener.SimpleForwardingServerCallListener<>(delegate) {
                    @Override public void onMessage(ReqT message) { withMdc(correlation, () -> super.onMessage(message)); }
                    @Override public void onHalfClose() { withMdc(correlation, super::onHalfClose); }
                    @Override public void onCancel() { withMdc(correlation, super::onCancel); }
                    @Override public void onComplete() { withMdc(correlation, super::onComplete); }
                    @Override public void onReady() { withMdc(correlation, super::onReady); }
                };
            }
        };
    }

    public static ClientInterceptor client(String secret) {
        InternalSigner signer = new InternalSigner(secret);
        return new ClientInterceptor() {
            @Override
            public <ReqT, RespT> ClientCall<ReqT, RespT> interceptCall(
                    MethodDescriptor<ReqT, RespT> method, CallOptions options, Channel next) {
                return new ForwardingClientCall.SimpleForwardingClientCall<>(next.newCall(method, options)) {
                    @Override
                    public void start(Listener<RespT> responseListener, Metadata headers) {
                        Caller caller = caller();
                        String correlation = caller.correlationId();
                        String user = caller.userId() == null ? "" : caller.userId().toString();
                        String roles = String.join(",", caller.roles().stream().sorted().toList());
                        String timestamp = Long.toString(Instant.now().getEpochSecond());
                        headers.put(CORRELATION, correlation);
                        headers.put(USER, user);
                        headers.put(ROLES, roles);
                        headers.put(TIMESTAMP, timestamp);
                        headers.put(SIGNATURE, signer.sign(correlation + "\n" + user + "\n" + roles + "\n" + timestamp));
                        withMdc(correlation, () -> log.info("gRPC outbound method={} correlationId={} userId={}",
                                method.getFullMethodName(), correlation, user));
                        super.start(new ForwardingClientCallListener.SimpleForwardingClientCallListener<>(responseListener) {
                            @Override public void onClose(Status status, Metadata trailers) {
                                withMdc(correlation, () -> {
                                    log.info("gRPC result method={} status={} correlationId={}",
                                            method.getFullMethodName(), status.getCode(), correlation);
                                    super.onClose(status, trailers);
                                });
                            }
                        }, headers);
                    }
                };
            }
        };
    }

    private static Caller caller() {
        RequestContext inherited = RequestContext.current();
        if (!"system".equals(inherited.correlationId()) || inherited.userId() != null) {
            return new Caller(inherited.correlationId(), inherited.userId(), inherited.roles());
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        UUID userId = null;
        Set<String> roles = Set.of("SERVICE");
        if (authentication != null && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getPrincipal())) {
            try { userId = UUID.fromString(authentication.getName()); } catch (IllegalArgumentException ignored) {}
            roles = authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                    .map(role -> role.startsWith("ROLE_") ? role.substring(5) : role)
                    .collect(Collectors.toSet());
        }
        String correlation = MDC.get("correlationId");
        return new Caller(correlation == null ? UUID.randomUUID().toString() : correlation, userId, roles);
    }

    private static Metadata.Key<String> key(String name) {
        return Metadata.Key.of(name, Metadata.ASCII_STRING_MARSHALLER);
    }

    private static String value(Metadata headers, Metadata.Key<String> key, String fallback) {
        String value = headers.get(key);
        return value == null ? fallback : value;
    }

    private static void withMdc(String correlationId, Runnable action) {
        String previous = MDC.get("correlationId");
        MDC.put("correlationId", correlationId);
        try {
            action.run();
        } finally {
            if (previous == null) MDC.remove("correlationId");
            else MDC.put("correlationId", previous);
        }
    }

    private record Caller(String correlationId, UUID userId, Set<String> roles) {}
}
