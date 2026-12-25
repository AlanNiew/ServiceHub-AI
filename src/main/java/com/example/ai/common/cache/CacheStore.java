package com.example.ai.common.cache;

import java.time.Duration;
import java.util.Optional;

/**
 * Minimal cache abstraction: Redis in production, in-memory in dev/test.
 */
public interface CacheStore {

    Optional<String> get(String key);

    void put(String key, String value, Duration ttl);

    void evict(String key);

    /**
     * Atomically increments a counter and returns the new value. The TTL is applied
     * when the counter is first created.
     */
    long increment(String key, Duration ttl);
}
