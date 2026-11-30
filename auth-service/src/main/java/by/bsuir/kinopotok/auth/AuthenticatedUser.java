package by.bsuir.kinopotok.auth;

import java.util.List;
import java.util.UUID;

public record AuthenticatedUser(
        UUID id,
        String email,
        String displayName,
        List<String> roles,
        String sessionId
) {
    public AuthenticatedUser {
        roles = List.copyOf(roles);
    }
}
