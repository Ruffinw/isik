package by.bsuir.kinopotok.auth;

import java.time.Instant;

public record AuthResult(String accessToken, Instant expiresAt, AuthenticatedUser user) {
}
