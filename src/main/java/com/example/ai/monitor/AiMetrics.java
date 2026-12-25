package com.example.ai.monitor;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-process metrics for AI calls and agent tool executions (exposed via /api/monitor/overview).
 */
@Component
@RequiredArgsConstructor
public class AiMetrics {

    private final MeterRegistry meterRegistry;

    private final ConcurrentHashMap<String, Stat> scenes = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Stat> tools = new ConcurrentHashMap<>();

    public void recordAi(String scene, String status, long durationMs, int promptTokens, int completionTokens) {
        String normalizedScene = scene == null ? "UNKNOWN" : scene;
        String normalizedStatus = status == null ? "UNKNOWN" : status;
        Stat stat = scenes.computeIfAbsent(normalizedScene, k -> new Stat());
        Counter.builder("ai.calls").tag("scene", normalizedScene).tag("status", normalizedStatus)
                .register(meterRegistry).increment();
        Counter.builder("ai.tokens").tag("scene", normalizedScene).tag("type", "prompt")
                .register(meterRegistry).increment(Math.max(promptTokens, 0));
        Counter.builder("ai.tokens").tag("scene", normalizedScene).tag("type", "completion")
                .register(meterRegistry).increment(Math.max(completionTokens, 0));
        Timer.builder("ai.call.duration").tag("scene", normalizedScene).tag("status", normalizedStatus)
                .register(meterRegistry).record(Math.max(durationMs, 0), TimeUnit.MILLISECONDS);
        stat.calls.incrementAndGet();
        if ("SUCCESS".equals(status)) {
            stat.success.incrementAndGet();
        } else if ("DEGRADED".equals(status)) {
            stat.degraded.incrementAndGet();
        } else {
            stat.failed.incrementAndGet();
        }
        stat.promptTokens.addAndGet(promptTokens);
        stat.completionTokens.addAndGet(completionTokens);
        stat.totalDurationMs.addAndGet(durationMs);
        stat.maxDurationMs.accumulateAndGet(durationMs, Math::max);
    }

    public void recordTool(String toolName, boolean success, long durationMs) {
        String normalizedTool = toolName == null ? "unknown" : toolName;
        String status = success ? "success" : "failure";
        Stat stat = tools.computeIfAbsent(normalizedTool, k -> new Stat());
        Counter.builder("agent.tool.calls").tag("tool", normalizedTool).tag("status", status)
                .register(meterRegistry).increment();
        Timer.builder("agent.tool.duration").tag("tool", normalizedTool).tag("status", status)
                .register(meterRegistry).record(Math.max(durationMs, 0), TimeUnit.MILLISECONDS);
        stat.calls.incrementAndGet();
        if (success) {
            stat.success.incrementAndGet();
        } else {
            stat.failed.incrementAndGet();
        }
        stat.totalDurationMs.addAndGet(durationMs);
        stat.maxDurationMs.accumulateAndGet(durationMs, Math::max);
    }

    public Map<String, Object> snapshot() {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> sceneMap = new LinkedHashMap<>();
        long totalCalls = 0;
        long totalTokens = 0;
        long success = 0;
        long degraded = 0;
        long failed = 0;
        for (Map.Entry<String, Stat> e : scenes.entrySet()) {
            sceneMap.put(e.getKey(), e.getValue().toMap());
            totalCalls += e.getValue().calls.get();
            totalTokens += e.getValue().promptTokens.get() + e.getValue().completionTokens.get();
            success += e.getValue().success.get();
            degraded += e.getValue().degraded.get();
            failed += e.getValue().failed.get();
        }
        Map<String, Object> toolMap = new LinkedHashMap<>();
        for (Map.Entry<String, Stat> e : tools.entrySet()) {
            toolMap.put(e.getKey(), e.getValue().toMap());
        }
        result.put("totalCalls", totalCalls);
        result.put("success", success);
        result.put("degraded", degraded);
        result.put("failed", failed);
        result.put("totalTokens", totalTokens);
        result.put("degradeRate", totalCalls == 0 ? 0.0 : round((double) degraded / totalCalls));
        result.put("failureRate", totalCalls == 0 ? 0.0 : round((double) (failed + degraded) / totalCalls));
        result.put("byScene", sceneMap);
        result.put("tools", toolMap);
        return result;
    }

    private static double round(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }

    private static final class Stat {
        final AtomicLong calls = new AtomicLong();
        final AtomicLong success = new AtomicLong();
        final AtomicLong degraded = new AtomicLong();
        final AtomicLong failed = new AtomicLong();
        final AtomicLong promptTokens = new AtomicLong();
        final AtomicLong completionTokens = new AtomicLong();
        final AtomicLong totalDurationMs = new AtomicLong();
        final AtomicLong maxDurationMs = new AtomicLong();

        Map<String, Object> toMap() {
            long c = calls.get();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("calls", c);
            m.put("success", success.get());
            m.put("degraded", degraded.get());
            m.put("failed", failed.get());
            m.put("promptTokens", promptTokens.get());
            m.put("completionTokens", completionTokens.get());
            m.put("totalTokens", promptTokens.get() + completionTokens.get());
            m.put("avgDurationMs", c == 0 ? 0 : totalDurationMs.get() / c);
            m.put("maxDurationMs", maxDurationMs.get());
            return m;
        }
    }
}
