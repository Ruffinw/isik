package by.bsuir.kinopotok.gateway;

import by.bsuir.kinopotok.contracts.AuthenticationRequiredException;
import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.NotFoundException;
import graphql.GraphQLError;
import graphql.GraphqlErrorBuilder;
import org.springframework.graphql.data.method.annotation.GraphQlExceptionHandler;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;

import java.util.Map;

@ControllerAdvice
public class GraphQlExceptionAdvice {
    @GraphQlExceptionHandler
    public GraphQLError handle(NotFoundException exception) {
        return error("NOT_FOUND", exception.getMessage());
    }

    @GraphQlExceptionHandler
    public GraphQLError handle(BusinessRuleException exception) {
        return error("BUSINESS_RULE", exception.getMessage());
    }

    @GraphQlExceptionHandler
    public GraphQLError handle(AuthenticationRequiredException exception) {
        return error("UNAUTHENTICATED", exception.getMessage());
    }

    @GraphQlExceptionHandler
    public GraphQLError handle(AccessDeniedException exception) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getPrincipal())) {
            return error("UNAUTHENTICATED", "Требуется аутентификация");
        }
        return error("FORBIDDEN", "Недостаточно прав для выполнения операции");
    }

    private GraphQLError error(String code, String message) {
        return GraphqlErrorBuilder.newError().message(message).extensions(Map.of("code", code)).build();
    }
}
