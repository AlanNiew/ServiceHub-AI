package com.example.ai.common.cache;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe in-memory cache with per-entry TTL. Intended for local development and tests.
 */
@Component
@ConditionalOnProperty(name = "app.cache.type", havingValue = "memory", matchIfMissing = true)
public class InMemoryCacheStore implements CacheStore {

    private record Entry(String value, long expireAtMillis) {
        boolean expired(long now) {
            return now > expireAtMillis;
        }
    }

    private final ConcurrentHashMap<String, Entry> store = new ConcurrentHashMap<>();

    @Override
    public Optional<String> get(String key) {
        Entry entry = store.get(key);
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.expired(System.currentTimeMillis())) {
            store.remove(key, entry);
            return Optional.empty();
        }
        return Optional.of(entry.value());
    }

    @Override
    public void put(String key, String value, Duration ttl) {
        store.put(key, new Entry(value, System.currentTimeMillis() + ttl.toMillis()));
    }

    @Override
    public void evict(String key) {
        store.remove(key);
    }

    @Override
    public long increment(String key, Duration ttl) {
        long now = System.currentTimeMillis();
        Entry updated = store.compute(key, (k, old) -> {
            if (old == null || old.expired(now)) {
                return new Entry("1", now + ttl.toMillis());
            }
            long next = Long.parseLong(old.value()) + 1;
            return new Entry(Long.toString(next), old.expireAtMillis());
        });
        return Long.parseLong(updated.value());
    }
}
