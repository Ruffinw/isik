package by.bsuir.kinopotok.auth;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name = "kinopotok.redis.enabled", havingValue = "false", matchIfMissing = true)
public class InMemorySessionStore implements SessionStore {
    private final ConcurrentHashMap<String, SessionRecord> sessions = new ConcurrentHashMap<>();

    @Override
    public void save(SessionRecord session, Duration ttl) {
        sessions.put(session.sessionId(), session);
    }

    @Override
    public Optional<SessionRecord> find(String sessionId) {
        SessionRecord session = sessions.get(sessionId);
        if (session != null && session.expiresAt().isBefore(Instant.now())) {
            sessions.remove(sessionId);
            return Optional.empty();
        }
        return Optional.ofNullable(session);
    }

    @Override
    public void delete(String sessionId) {
        sessions.remove(sessionId);
    }
}
