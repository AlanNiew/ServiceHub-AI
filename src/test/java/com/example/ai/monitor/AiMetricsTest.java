package com.example.ai.monitor;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AiMetricsTest {

    @Test
    void exportsAiCallTokensDurationsAndToolCallsToMicrometer() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AiMetrics metrics = new AiMetrics(registry);

        metrics.recordAi("RAG", "SUCCESS", 125, 30, 12);
        metrics.recordTool("queryOrder", false, 40);

        assertEquals(1.0, registry.get("ai.calls").tag("scene", "RAG").tag("status", "SUCCESS").counter().count());
        assertEquals(30.0, registry.get("ai.tokens").tag("scene", "RAG").tag("type", "prompt").counter().count());
        assertEquals(12.0, registry.get("ai.tokens").tag("scene", "RAG").tag("type", "completion").counter().count());
        assertEquals(1, registry.get("ai.call.duration").tag("scene", "RAG").timer().count());
        assertEquals(1.0, registry.get("agent.tool.calls").tag("tool", "queryOrder")
                .tag("status", "failure").counter().count());
    }
}
