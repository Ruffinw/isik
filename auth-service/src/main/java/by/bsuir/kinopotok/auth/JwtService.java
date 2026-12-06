package by.bsuir.kinopotok.auth;

import by.bsuir.kinopotok.contracts.AuthenticationRequiredException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {
    private final SecretKey key;
    private final Duration ttl;

    public JwtService(@Value("${JWT_SECRET:${kinopotok.security.jwt-secret:}}") String secret,
                      @Value("${kinopotok.security.session-ttl:PT2H}") Duration ttl) {
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("JWT_SECRET должен содержать не менее 32 символов");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.ttl = ttl;
    }

    public TokenIssue issue(AuthenticatedUser user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(ttl);
        String token = Jwts.builder()
                .subject(user.id().toString())
                .id(user.sessionId())
                .claim("email", user.email())
                .claim("name", user.displayName())
                .claim("roles", user.roles())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key)
                .compact();
        return new TokenIssue(token, expiresAt, ttl);
    }

    public Claims parse(String token) {
        try {
            return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        } catch (RuntimeException exception) {
            throw new AuthenticationRequiredException("JWT недействителен или истёк");
        }
    }

    public record TokenIssue(String token, Instant expiresAt, Duration ttl) {
    }
}
