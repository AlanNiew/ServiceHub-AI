package com.example.ai.common.ratelimit;

import com.example.ai.common.cache.CacheStore;
import com.example.ai.common.config.AppProperties;
import com.example.ai.common.exception.RateLimitExceededException;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Fixed-window rate limiter built on {@link CacheStore}.
 */
@Service
public class RateLimitService {

    private final CacheStore cacheStore;
    private final AppProperties properties;

    public RateLimitService(CacheStore cacheStore, AppProperties properties) {
        this.cacheStore = cacheStore;
        this.properties = properties;
    }

    public void checkChat(Long userId) {
        check("rl:chat:" + userId, properties.getRateLimit().getChatPerMinute(),
                "对话请求过于频繁，请稍后再试");
    }

    public void checkRag(Long userId) {
        check("rl:rag:" + userId, properties.getRateLimit().getRagPerMinute(),
                "知识问答请求过于频繁，请稍后再试");
    }

    public void checkLogin(String ip) {
        check("rl:login:" + (ip == null ? "unknown" : ip), properties.getRateLimit().getLoginPerMinute(),
                "登录尝试过于频繁，请稍后再试");
    }

    private void check(String key, int limit, String message) {
        if (!properties.getRateLimit().isEnabled() || limit <= 0) {
            return;
        }
        long count = cacheStore.increment(key, Duration.ofMinutes(1));
        if (count > limit) {
            throw new RateLimitExceededException(message);
        }
    }
}
