package by.bsuir.kinopotok.runtime;

import io.grpc.Context;

import java.util.Set;
import java.util.UUID;

public record RequestContext(String correlationId, UUID userId, Set<String> roles) {
    static final Context.Key<RequestContext> KEY = Context.key("kinopotok-request-context");

    public static RequestContext current() {
        RequestContext value = KEY.get();
        return value == null ? new RequestContext("system", null, Set.of("SERVICE")) : value;
    }

    public boolean hasRole(String role) {
        return roles.contains(role) || roles.contains("ADMIN");
    }
}
