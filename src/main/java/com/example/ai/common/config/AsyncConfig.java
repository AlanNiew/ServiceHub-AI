package com.example.ai.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Dedicated pool for SSE streaming turns so servlet threads are released immediately.
 */
@Configuration
public class AsyncConfig {

    @Bean(name = "chatStreamExecutor", destroyMethod = "shutdown")
    public ExecutorService chatStreamExecutor() {
        AtomicInteger seq = new AtomicInteger();
        return Executors.newFixedThreadPool(8, r -> {
            Thread t = new Thread(r, "chat-stream-" + seq.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
    }
}
