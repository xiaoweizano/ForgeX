<!-- forgex:begin:org.forgex.cache.caffeine -->
## Caching (Caffeine)

Local caching on the Spring cache abstraction with a bounded Caffeine cache manager
(maximum size and TTL from configuration).

| Annotation | Use |
|---|---|
| `@Cacheable("name")` | Cache a method result |
| `@CacheEvict("name")` | Invalidate entries on mutation |
| `@CachePut("name")` | Update an entry with the method result |

Caches are created on first use; call sites never depend on the cache implementation. Swap in a
distributed cache manager (for example Redis) without touching annotated methods.
<!-- forgex:end:org.forgex.cache.caffeine -->
