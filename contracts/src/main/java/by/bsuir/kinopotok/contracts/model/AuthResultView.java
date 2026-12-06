package by.bsuir.kinopotok.contracts.model;

import java.time.Instant;

public record AuthResultView(String accessToken, Instant expiresAt, PrincipalView user) {
}
