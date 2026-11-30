package by.bsuir.kinopotok.integration;

import by.bsuir.kinopotok.contracts.port.CacheStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

@Component
@ConditionalOnProperty(name = "kinopotok.redis.enabled", havingValue = "true")
public class RedisCacheStore implements CacheStore {
    private static final String PREFIX = "kinopotok:cache:";
    private final StringRedisTemplate redis;

    public RedisCacheStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Optional<String> get(String key) {
        return Optional.ofNullable(redis.opsForValue().get(PREFIX + key));
    }

    @Override
    public void put(String key, String value, Duration ttl) {
        redis.opsForValue().set(PREFIX + key, value, ttl);
    }

    @Override
    public void evict(String key) {
        redis.delete(PREFIX + key);
    }
}
