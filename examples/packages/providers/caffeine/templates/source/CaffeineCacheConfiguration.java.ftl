package ${project.packageName}.cache;

import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.cache.caffeine.CaffeineCacheManager;

/**
 * Bounded, TTL-aware local cache manager. Apply caching with the standard annotations
 * ({@code @Cacheable}, {@code @CacheEvict}); swap this manager for a distributed one without
 * touching call sites.
 */
@Configuration
@EnableCaching
public class CaffeineCacheConfiguration {

    @Bean
    public CacheManager cacheManager(
            @Value("${"$"}{forgex.cache.maximum-size:1000}") long maximumSize,
            @Value("${"$"}{forgex.cache.expire-after-write-seconds:600}") long expireAfterWriteSeconds) {
        CaffeineCacheManager manager = new CaffeineCacheManager();
        manager.setCaffeine(Caffeine.newBuilder()
                .maximumSize(maximumSize)
                .expireAfterWrite(Duration.ofSeconds(expireAfterWriteSeconds))
                .recordStats());
        return manager;
    }
}
