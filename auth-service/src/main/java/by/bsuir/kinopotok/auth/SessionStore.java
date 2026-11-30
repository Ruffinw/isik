package by.bsuir.kinopotok.auth;

import java.time.Duration;
import java.util.Optional;

public interface SessionStore {
    void save(SessionRecord session, Duration ttl);

    Optional<SessionRecord> find(String sessionId);

    void delete(String sessionId);
}
