package by.bsuir.kinopotok.integration;

import by.bsuir.kinopotok.contracts.port.CacheStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name = "kinopotok.redis.enabled", havingValue = "false", matchIfMissing = true)
public class InMemoryCacheStore implements CacheStore {
    private final ConcurrentHashMap<String, Entry> values = new ConcurrentHashMap<>();

    @Override
    public Optional<String> get(String key) {
        Entry entry = values.get(key);
        if (entry != null && entry.expiresAt().isBefore(Instant.now())) {
            values.remove(key);
            return Optional.empty();
        }
        return entry == null ? Optional.empty() : Optional.of(entry.value());
    }

    @Override
    public void put(String key, String value, Duration ttl) {
        values.put(key, new Entry(value, Instant.now().plus(ttl)));
    }

    @Override
    public void evict(String key) {
        values.remove(key);
    }

    private record Entry(String value, Instant expiresAt) {
    }
}
