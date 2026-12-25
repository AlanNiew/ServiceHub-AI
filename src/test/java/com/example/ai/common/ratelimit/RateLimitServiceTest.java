package com.example.ai.common.ratelimit;

import com.example.ai.common.cache.CacheStore;
import com.example.ai.common.config.AppProperties;
import com.example.ai.common.exception.RateLimitExceededException;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RateLimitServiceTest {

    @Test
    void allowsRequestsThroughLimitAndRejectsTheNextOne() {
        CacheStore cacheStore = mock(CacheStore.class);
        AppProperties properties = new AppProperties();
        properties.getRateLimit().setChatPerMinute(1);
        RateLimitService service = new RateLimitService(cacheStore, properties);
        when(cacheStore.increment("rl:chat:17", Duration.ofMinutes(1))).thenReturn(1L, 2L);

        assertDoesNotThrow(() -> service.checkChat(17L));
        RateLimitExceededException exception = assertThrows(RateLimitExceededException.class,
                () -> service.checkChat(17L));

        assertEquals(429, exception.getStatus());
        assertEquals("RATE_LIMITED", exception.getErrorCode());
        verify(cacheStore, org.mockito.Mockito.times(2)).increment("rl:chat:17", Duration.ofMinutes(1));
    }

    @Test
    void disabledRateLimitDoesNotIncrementCache() {
        CacheStore cacheStore = mock(CacheStore.class);
        AppProperties properties = new AppProperties();
        properties.getRateLimit().setEnabled(false);
        RateLimitService service = new RateLimitService(cacheStore, properties);

        assertDoesNotThrow(() -> service.checkLogin("192.0.2.10"));

        verify(cacheStore, never()).increment("rl:login:192.0.2.10", Duration.ofMinutes(1));
    }
}
