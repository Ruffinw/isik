package by.bsuir.kinopotok.catalog;

import by.bsuir.kinopotok.contracts.model.ContentView;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CatalogCacheTest {
    @Test
    void redisFailureFallsBackToDatabase() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new IllegalStateException("redis down"));
        CatalogCache cache = new CatalogCache(redis, new ObjectMapper().findAndRegisterModules());
        ContentView expected = content("Database", LocalDateTime.now());

        ContentView actual = cache.get(expected.id(), expected::updatedAt, () -> expected);

        assertThat(actual).isEqualTo(expected);
    }

    @Test
    void staleMutationResultCannotOverwriteNewerDatabaseValue() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any())).thenReturn(true);
        CatalogCache cache = new CatalogCache(redis, new ObjectMapper().findAndRegisterModules());
        LocalDateTime oldVersion = LocalDateTime.now().minusSeconds(1);
        LocalDateTime newVersion = LocalDateTime.now();
        ContentView stale = content("Stale", oldVersion);
        ContentView latest = content("Latest", newVersion);

        ContentView actual = cache.mutate(stale.id(), () -> stale, () -> newVersion, () -> latest);

        assertThat(actual.title()).isEqualTo("Latest");
        assertThat(actual.updatedAt()).isEqualTo(newVersion);
    }

    private ContentView content(String title, LocalDateTime updatedAt) {
        return new ContentView(UUID.fromString("11111111-1111-1111-1111-111111111111"), title, "MOVIE", null,
                2026, 90, "12+", "PUBLISHED", 8.0, 1, updatedAt, List.of(), updatedAt);
    }
}
