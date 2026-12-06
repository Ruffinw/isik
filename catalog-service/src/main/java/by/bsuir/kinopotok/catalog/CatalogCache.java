package by.bsuir.kinopotok.catalog;

import by.bsuir.kinopotok.contracts.model.ContentView;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;

@Component
class CatalogCache {
    private static final Logger log = LoggerFactory.getLogger(CatalogCache.class);
    private static final Duration TTL = Duration.ofMinutes(5);
    private static final Duration LOCK_TTL = Duration.ofSeconds(10);
    private static final DefaultRedisScript<Long> UNLOCK = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final ConcurrentHashMap<UUID, ReentrantReadWriteLock> localLocks = new ConcurrentHashMap<>();

    CatalogCache(StringRedisTemplate redis, ObjectMapper mapper) {
        this.redis = redis;
        this.mapper = mapper;
    }

    ContentView get(UUID id, Supplier<LocalDateTime> databaseVersion, Supplier<ContentView> database) {
        ReentrantReadWriteLock.ReadLock local = lock(id).readLock();
        local.lock();
        try {
            LocalDateTime version = databaseVersion.get();
            Optional<ContentView> cached = read(id);
            if (cached.filter(value -> !value.updatedAt().isBefore(version)).isPresent()) return cached.get();
        } finally {
            local.unlock();
        }
        return refresh(id, databaseVersion, database);
    }

    ContentView mutate(UUID id, Supplier<ContentView> mutation, Supplier<LocalDateTime> databaseVersion,
                       Supplier<ContentView> database) {
        ReentrantReadWriteLock.WriteLock local = lock(id).writeLock();
        local.lock();
        String owner = acquireDistributedLock(id);
        try {
            ContentView value = mutation.get();
            write(id, value);
            // A Redis outage can make the distributed lock temporarily unavailable.  In that
            // case another instance may commit a newer value before this instance writes its
            // result.  Rechecking the database version prevents that older value from becoming
            // the cache winner after Redis has recovered.
            LocalDateTime committedVersion = databaseVersion.get();
            if (value.updatedAt().isBefore(committedVersion)) {
                ContentView latest = database.get();
                write(id, latest);
                return latest;
            }
            return value;
        } finally {
            releaseDistributedLock(id, owner);
            local.unlock();
        }
    }

    private ContentView refresh(UUID id, Supplier<LocalDateTime> databaseVersion, Supplier<ContentView> database) {
        ReentrantReadWriteLock.WriteLock local = lock(id).writeLock();
        local.lock();
        String owner = acquireDistributedLock(id);
        try {
            for (int attempt = 0; attempt < 3; attempt++) {
                LocalDateTime expected = databaseVersion.get();
                Optional<ContentView> cached = read(id);
                if (cached.filter(value -> !value.updatedAt().isBefore(expected)).isPresent()) return cached.get();
                ContentView value = database.get();
                write(id, value);
                LocalDateTime afterWrite = databaseVersion.get();
                if (!value.updatedAt().isBefore(afterWrite)) return value;
            }
            ContentView latest = database.get();
            write(id, latest);
            return latest;
        } finally {
            releaseDistributedLock(id, owner);
            local.unlock();
        }
    }

    private Optional<ContentView> read(UUID id) {
        try {
            String value = redis.opsForValue().get(cacheKey(id));
            return value == null ? Optional.empty() : Optional.of(mapper.readValue(value, ContentView.class));
        } catch (Exception exception) {
            log.warn("Redis недоступен: чтение Catalog продолжается из БД");
            return Optional.empty();
        }
    }

    private void write(UUID id, ContentView value) {
        try {
            redis.opsForValue().set(cacheKey(id), mapper.writeValueAsString(value), TTL);
        } catch (Exception exception) {
            log.warn("Redis недоступен: результат Catalog не закеширован");
        }
    }

    private String acquireDistributedLock(UUID id) {
        String owner = UUID.randomUUID().toString();
        try {
            for (int attempt = 0; attempt < 20; attempt++) {
                if (Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(lockKey(id), owner, LOCK_TTL))) return owner;
                Thread.sleep(25L);
            }
            log.warn("Не удалось получить Redis-lock для contentId={}, используется проверка версии БД", id);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (Exception exception) {
            log.warn("Redis недоступен: распределённая блокировка пропущена для contentId={}", id);
        }
        return null;
    }

    private void releaseDistributedLock(UUID id, String owner) {
        if (owner == null) return;
        try {
            redis.execute(UNLOCK, List.of(lockKey(id)), owner);
        } catch (Exception exception) {
            log.warn("Не удалось освободить Redis-lock contentId={}; TTL удалит его автоматически", id);
        }
    }

    private String cacheKey(UUID id) { return "kinopotok:catalog:content:" + id; }
    private String lockKey(UUID id) { return "kinopotok:catalog:lock:" + id; }
    private ReentrantReadWriteLock lock(UUID id) { return localLocks.computeIfAbsent(id, ignored -> new ReentrantReadWriteLock()); }
}
