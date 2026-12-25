package com.example.ai.tool;

import com.example.ai.common.util.JsonUtils;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

/**
 * Spring AI {@link ToolCallback} that delegates to {@link BusinessToolExecutor} directly
 * (no reflection, no implicit Spring bean exposure): the model can only reach tools registered here.
 */
public class BusinessToolCallback implements ToolCallback {

    private final ToolSpec spec;
    private final ToolCallContext context;
    private final BusinessToolExecutor executor;

    public BusinessToolCallback(ToolSpec spec, ToolCallContext context, BusinessToolExecutor executor) {
        this.spec = spec;
        this.context = context;
        this.executor = executor;
    }

    public String toolName() {
        return spec.name();
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return ToolDefinition.builder()
                .name(spec.name())
                .description(spec.description())
                .inputSchema(JsonUtils.toJson(spec.inputSchema()))
                .build();
    }

    @Override
    public String call(String toolInput) {
        ToolResult result = executor.execute(context, spec.name(), toolInput);
        return result.envelopeJson();
    }
}
