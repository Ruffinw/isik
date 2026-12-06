package by.bsuir.kinopotok.auth;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

@Component
@ConditionalOnProperty(name = "kinopotok.redis.enabled", havingValue = "true", matchIfMissing = true)
public class RedisSessionStore implements SessionStore {
    private static final String PREFIX = "kinopotok:session:";
    private final StringRedisTemplate redis;

    public RedisSessionStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void save(SessionRecord session, Duration ttl) {
        redis.opsForValue().set(PREFIX + session.sessionId(), session.encode(), ttl);
    }

    @Override
    public Optional<SessionRecord> find(String sessionId) {
        String value = redis.opsForValue().get(PREFIX + sessionId);
        return value == null ? Optional.empty() : Optional.of(SessionRecord.decode(value));
    }

    @Override
    public void delete(String sessionId) {
        redis.delete(PREFIX + sessionId);
    }
}
