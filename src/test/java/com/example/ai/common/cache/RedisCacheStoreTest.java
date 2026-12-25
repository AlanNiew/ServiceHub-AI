package com.example.ai.common.cache;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisCacheStoreTest {

    @Test
    @SuppressWarnings("unchecked")
    void incrementUsesOneScriptToSetTtlAtomically() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        RedisCacheStore cacheStore = new RedisCacheStore(redisTemplate);
        when(redisTemplate.execute(any(RedisScript.class), eq(List.of("rl:login:127.0.0.1")), eq("60000")))
                .thenReturn(1L);

        long count = cacheStore.increment("rl:login:127.0.0.1", Duration.ofMinutes(1));

        assertEquals(1L, count);
        var scriptCaptor = org.mockito.ArgumentCaptor.forClass(RedisScript.class);
        verify(redisTemplate).execute(scriptCaptor.capture(), eq(List.of("rl:login:127.0.0.1")), eq("60000"));
        String script = scriptCaptor.getValue().getScriptAsString();
        assertTrue(script.contains("redis.call('INCR'"));
        assertTrue(script.contains("redis.call('PEXPIRE'"));
        assertTrue(script.indexOf("INCR") < script.indexOf("PEXPIRE"));
    }
}
