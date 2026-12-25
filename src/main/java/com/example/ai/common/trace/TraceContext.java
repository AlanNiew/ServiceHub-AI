package com.example.ai.common.trace;

import org.slf4j.MDC;

import java.util.UUID;

public final class TraceContext {

    public static final String MDC_KEY = "traceId";
    public static final String HEADER = "X-Trace-Id";

    private TraceContext() {
    }

    public static String currentTraceId() {
        String traceId = MDC.get(MDC_KEY);
        return traceId == null ? generateTraceId() : traceId;
    }

    public static String generateTraceId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    /** Captures the current trace id and restores the worker thread's MDC after the task completes. */
    public static Runnable wrap(Runnable task) {
        String capturedTraceId = MDC.get(MDC_KEY);
        return () -> {
            String previousTraceId = MDC.get(MDC_KEY);
            if (capturedTraceId == null) {
                MDC.remove(MDC_KEY);
            } else {
                MDC.put(MDC_KEY, capturedTraceId);
            }
            try {
                task.run();
            } finally {
                if (previousTraceId == null) {
                    MDC.remove(MDC_KEY);
                } else {
                    MDC.put(MDC_KEY, previousTraceId);
                }
            }
        };
    }
}
