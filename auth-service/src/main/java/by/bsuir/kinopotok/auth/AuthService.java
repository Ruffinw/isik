package by.bsuir.kinopotok.auth;

import by.bsuir.kinopotok.contracts.AuthenticationRequiredException;
import by.bsuir.kinopotok.contracts.BusinessRuleException;
import by.bsuir.kinopotok.identity.IdentityService;
import io.jsonwebtoken.Claims;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class AuthService {
    private final AuthRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final SessionStore sessionStore;
    private final IdentityService identityService;

    public AuthService(AuthRepository repository, PasswordEncoder passwordEncoder, JwtService jwtService,
                       SessionStore sessionStore, IdentityService identityService) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.sessionStore = sessionStore;
        this.identityService = identityService;
    }

    public AuthResult register(String email, String displayName, String password) {
        if (email == null || !email.contains("@")) throw new BusinessRuleException("Укажите корректный email");
        if (displayName == null || displayName.isBlank()) throw new BusinessRuleException("Имя пользователя обязательно");
        if (password == null || password.length() < 8) throw new BusinessRuleException("Пароль должен содержать не менее 8 символов");
        if (repository.findByEmail(email).isPresent()) throw new BusinessRuleException("Пользователь с таким email уже существует");
        AuthRepository.AuthUser user = repository.create(email, displayName, passwordEncoder.encode(password));
        identityService.createUser(user.id(), user.email(), user.displayName(), user.roles());
        return createSession(user);
    }

    public AuthResult login(String email, String password) {
        AuthRepository.AuthUser user = repository.findByEmail(email == null ? "" : email)
                .orElseThrow(() -> new AuthenticationRequiredException("Неверный email или пароль"));
        if (!"ACTIVE".equals(user.status()) || password == null
                || !passwordEncoder.matches(password, user.passwordHash())) {
            throw new AuthenticationRequiredException("Неверный email или пароль");
        }
        return createSession(user);
    }

    public AuthenticatedUser authenticate(String token) {
        Claims claims = jwtService.parse(token);
        String sessionId = claims.getId();
        SessionRecord session = sessionStore.find(sessionId)
                .orElseThrow(() -> new AuthenticationRequiredException("Активная сессия отсутствует в Redis"));
        if (!claims.getSubject().equals(session.userId().toString()) || session.expiresAt().isBefore(Instant.now())) {
            sessionStore.delete(sessionId);
            throw new AuthenticationRequiredException("Пользовательская сессия истекла");
        }
        return new AuthenticatedUser(session.userId(), session.email(), session.displayName(),
                session.roles(), session.sessionId());
    }

    public void logout(String sessionId) {
        sessionStore.delete(sessionId);
    }

    private AuthResult createSession(AuthRepository.AuthUser user) {
        String sessionId = UUID.randomUUID().toString();
        AuthenticatedUser principal = new AuthenticatedUser(user.id(), user.email(), user.displayName(),
                user.roles(), sessionId);
        JwtService.TokenIssue issue = jwtService.issue(principal);
        sessionStore.save(new SessionRecord(sessionId, user.id(), user.email(), user.displayName(),
                user.roles(), issue.expiresAt()), issue.ttl());
        return new AuthResult(issue.token(), issue.expiresAt(), principal);
    }
}
