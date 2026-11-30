package by.bsuir.kinopotok.security;

import by.bsuir.kinopotok.auth.AuthenticatedUser;
import by.bsuir.kinopotok.contracts.AuthenticationRequiredException;
import by.bsuir.kinopotok.contracts.model.UserView;
import by.bsuir.kinopotok.identity.IdentityService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
public class AuthenticationFacade {
    private final IdentityService identityService;

    public AuthenticationFacade(IdentityService identityService) {
        this.identityService = identityService;
    }

    public AuthenticatedUser current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated() || "anonymousUser".equals(authentication.getPrincipal())) {
            throw new AuthenticationRequiredException("Требуется аутентификация");
        }
        if (authentication.getPrincipal() instanceof AuthenticatedUser user) return user;
        UUID userId;
        try {
            userId = UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException exception) {
            userId = IdentityService.DEMO_USER_ID;
        }
        UserView identity = identityService.getUser(userId);
        List<String> roles = authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .map(role -> role.startsWith("ROLE_") ? role.substring(5) : role).toList();
        return new AuthenticatedUser(identity.id(), identity.email(), identity.displayName(), roles, null);
    }

    public UUID currentUserId() {
        return current().id();
    }
}
