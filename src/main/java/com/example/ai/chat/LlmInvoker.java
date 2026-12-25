package com.example.ai.chat;

import com.example.ai.common.config.AppProperties;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

/**
 * Invokes the ChatClient with a hard per-call timeout. Timeouts cancel the worker future
 * so a hung model call cannot block the request thread.
 */
@Component
@RequiredArgsConstructor
public class LlmInvoker {

    private final ChatClient chatClient;
    private final AppProperties props;

    private final ExecutorService executor = Executors.newFixedThreadPool(6, r -> {
        Thread t = new Thread(r, "llm-call");
        t.setDaemon(true);
        return t;
    });

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    public ChatResponse call(Prompt prompt) {
        int timeoutSeconds = Math.max(1, props.getAi().getTimeoutSeconds());
        int maxRetries = Math.max(0, Math.min(3, props.getAi().getMaxRetries()));
        for (int attempt = 0; ; attempt++) {
            Future<ChatResponse> future = executor.submit(() -> chatClient.prompt(prompt).call().chatResponse());
            try {
                ChatResponse response = future.get(timeoutSeconds, TimeUnit.SECONDS);
                if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
                    throw new IllegalStateException("模型返回为空");
                }
                return response;
            } catch (TimeoutException e) {
                future.cancel(true);
                throw new IllegalStateException("模型调用超时（>" + timeoutSeconds + "s）", e);
            } catch (ExecutionException e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                if (attempt >= maxRetries || !isRetryable(cause)) {
                    String msg = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
                    throw new IllegalStateException(msg, cause);
                }
                try {
                    Thread.sleep(retryDelayMillis(attempt));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("模型重试被中断", interrupted);
                }
            } catch (InterruptedException e) {
                future.cancel(true);
                Thread.currentThread().interrupt();
                throw new IllegalStateException("模型调用被中断");
            }
        }
    }

    static boolean isRetryable(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ResourceAccessException || cause instanceof HttpServerErrorException
                    || cause instanceof HttpClientErrorException.TooManyRequests || cause instanceof IOException) {
                return true;
            }
        }
        return false;
    }

    private static long retryDelayMillis(int completedRetries) {
        return Math.min(1000L, 100L << Math.min(completedRetries, 3));
    }

    public static int promptTokens(ChatResponse response) {
        Usage usage = usageOf(response);
        return usage == null || usage.getPromptTokens() == null ? 0 : usage.getPromptTokens();
    }

    public static int completionTokens(ChatResponse response) {
        Usage usage = usageOf(response);
        return usage == null || usage.getCompletionTokens() == null ? 0 : usage.getCompletionTokens();
    }

    private static Usage usageOf(ChatResponse response) {
        if (response == null || response.getMetadata() == null) {
            return null;
        }
        return response.getMetadata().getUsage();
    }
}
