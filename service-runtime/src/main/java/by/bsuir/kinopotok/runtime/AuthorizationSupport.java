package by.bsuir.kinopotok.runtime;

import io.grpc.Status;

import java.util.Arrays;
import java.util.UUID;

public final class AuthorizationSupport {
    private AuthorizationSupport() {}

    public static void requireAnyRole(String... roles) {
        RequestContext context = RequestContext.current();
        if (Arrays.stream(roles).noneMatch(context::hasRole)) {
            throw Status.PERMISSION_DENIED.withDescription("Недостаточно полномочий").asRuntimeException();
        }
    }

    public static void requireSubjectOrAdmin(UUID requestedUserId) {
        RequestContext context = RequestContext.current();
        if (context.hasRole("SERVICE")) return;
        if (context.userId() == null || (!context.userId().equals(requestedUserId) && !context.hasRole("ADMIN"))) {
            throw Status.PERMISSION_DENIED.withDescription("Нельзя выполнять операцию от имени другого пользователя")
                    .asRuntimeException();
        }
    }
}
