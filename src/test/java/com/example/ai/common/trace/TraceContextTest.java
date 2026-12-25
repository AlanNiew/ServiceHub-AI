package com.example.ai.common.trace;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockFilterChain;

import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraceContextTest {

    @Test
    void filterReplacesInvalidClientTraceIdWithSafeGeneratedId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceContext.HEADER, "bad trace\nvalue");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new TraceIdFilter().doFilter(request, response, chain);

        String traceId = response.getHeader(TraceContext.HEADER);
        assertNotEquals("bad trace\nvalue", traceId);
        assertTrue(traceId.matches("[A-Za-z0-9._-]{1,64}"));
    }

    @Test
    void wrappedAsyncTaskReceivesTraceIdAndRestoresWorkerMdc() throws Exception {
        var executor = Executors.newSingleThreadExecutor();
        AtomicReference<String> observed = new AtomicReference<>();
        try {
            MDC.put(TraceContext.MDC_KEY, "request-trace-123");
            executor.submit(TraceContext.wrap(() -> observed.set(MDC.get(TraceContext.MDC_KEY))))
                    .get(2, TimeUnit.SECONDS);

            assertEquals("request-trace-123", observed.get());
            assertNull(executor.submit(() -> MDC.get(TraceContext.MDC_KEY)).get(2, TimeUnit.SECONDS));
        } finally {
            MDC.remove(TraceContext.MDC_KEY);
            executor.shutdownNow();
        }
    }
}
