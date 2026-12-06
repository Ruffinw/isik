package by.bsuir.kinopotok.auth;

import by.bsuir.kinopotok.contracts.AuthenticationRequiredException;
import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.contracts.model.UserView;
import io.jsonwebtoken.Claims;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuthService {
    private final AuthRepository repository;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final SessionStore sessions;
    private final IdentityAuthClient identity;

    public AuthService(AuthRepository repository, PasswordEncoder encoder, JwtService jwt,
                       SessionStore sessions, IdentityAuthClient identity) {
        this.repository = repository;
        this.encoder = encoder;
        this.jwt = jwt;
        this.sessions = sessions;
        this.identity = identity;
    }

    public AuthResult register(UUID requestId, String email, String name, LocalDate birth, String password) {
        validateRegistration(email, name, password);
        Optional<UUID> completed = repository.operation(requestId);
        if (completed.isPresent()) {
            AuthRepository.User user = repository.byId(completed.get()).orElseThrow();
            UserView profile = identity.find(user.id()).orElseGet(() ->
                    identity.create(user.id(), user.email(), name, birth, List.of("CLIENT"), requestId));
            return session(user, profile);
        }
        if (repository.byEmail(email).isPresent()) throw new BusinessRuleException("Email уже зарегистрирован");

        UUID id = UUID.randomUUID();
        AuthRepository.User user = repository.create(requestId, id, email, encoder.encode(password));
        UserView profile = identity.find(user.id()).orElseGet(() ->
                identity.create(user.id(), email, name, birth, List.of("CLIENT"), requestId));
        return session(user, profile);
    }

    public AuthResult login(String email, String password) {
        AuthRepository.User user = repository.byEmail(email == null ? "" : email)
                .orElseThrow(() -> new AuthenticationRequiredException("Неверный email или пароль"));
        if (!"ACTIVE".equals(user.status()) || password == null || !encoder.matches(password, user.passwordHash())) {
            throw new AuthenticationRequiredException("Неверный email или пароль");
        }
        UserView profile = identity.get(user.id());
        if (!"ACTIVE".equals(profile.status())) throw new AuthenticationRequiredException("Учётная запись заблокирована");
        return session(user, profile);
    }

    public AuthenticatedUser authenticate(String token) {
        Claims claims = jwt.parse(token);
        SessionRecord session = sessions.find(claims.getId())
                .orElseThrow(() -> new AuthenticationRequiredException("Активная Redis-сессия отсутствует"));
        Instant now = Instant.now();
        if (!claims.getSubject().equals(session.userId().toString()) || session.expiresAt().isBefore(now)) {
            sessions.delete(session.sessionId());
            throw new AuthenticationRequiredException("Сессия истекла");
        }
        UserView profile = identity.get(session.userId());
        if (!"ACTIVE".equals(profile.status())) {
            sessions.delete(session.sessionId());
            throw new AuthenticationRequiredException("Учётная запись заблокирована");
        }
        // Roles are sourced from Identity on every validation. Removing ADMIN or EMPLOYEE
        // therefore takes effect for an already issued JWT instead of leaving stale privileges
        // in Redis until the token expires.
        SessionRecord current = new SessionRecord(session.sessionId(), session.userId(), session.email(),
                profile.displayName(), profile.roles(), session.expiresAt());
        if (!current.roles().equals(session.roles()) || !current.displayName().equals(session.displayName())) {
            sessions.save(current, Duration.between(now, session.expiresAt()));
        }
        return new AuthenticatedUser(current.userId(), current.email(), current.displayName(),
                current.roles(), current.sessionId());
    }

    public void logout(String sessionId) {
        sessions.delete(sessionId);
    }

    public void bootstrapAdmin(String email, String password) {
        if (email == null || email.isBlank() || password == null || password.isBlank()) return;
        UUID requestId = UUID.nameUUIDFromBytes(("bootstrap:" + email).getBytes(StandardCharsets.UTF_8));
        AuthRepository.User user = repository.byEmail(email).orElseGet(() ->
                repository.create(requestId, UUID.randomUUID(), email, encoder.encode(password)));
        identity.find(user.id()).orElseGet(() ->
                identity.create(user.id(), email, "Bootstrap Administrator", null, List.of("ADMIN"), requestId));
    }

    private void validateRegistration(String email, String name, String password) {
        if (email == null || !email.contains("@")) throw new BusinessRuleException("Некорректный email");
        if (name == null || name.isBlank()) throw new BusinessRuleException("Имя обязательно");
        if (password == null || password.length() < 8) {
            throw new BusinessRuleException("Пароль должен содержать не менее 8 символов");
        }
    }

    private AuthResult session(AuthRepository.User user, UserView profile) {
        String sessionId = UUID.randomUUID().toString();
        AuthenticatedUser principal = new AuthenticatedUser(user.id(), user.email(), profile.displayName(),
                profile.roles(), sessionId);
        JwtService.TokenIssue issue = jwt.issue(principal);
        sessions.save(new SessionRecord(sessionId, user.id(), user.email(), profile.displayName(),
                profile.roles(), issue.expiresAt()), issue.ttl());
        return new AuthResult(issue.token(), issue.expiresAt(), principal);
    }
}
