package com.example.ai.chat;

import com.example.ai.common.config.AppProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads versioned prompt templates from classpath:/prompts. Versions can be switched at runtime
 * through app.prompt.agent-version / rag-version (also exposed via the admin monitor API).
 */
@Service
@RequiredArgsConstructor
public class PromptService {

    private final AppProperties props;
    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public String agentTemplate(String version) {
        return template("agent-" + normalize(version));
    }

    public String ragTemplate(String version) {
        return template("rag-" + normalize(version));
    }

    public String intentTemplate() {
        return template("intent-v1");
    }

    public String currentAgentVersion() {
        return normalize(props.getPrompt().getAgentVersion());
    }

    public String currentRagVersion() {
        return normalize(props.getPrompt().getRagVersion());
    }

    public String template(String name) {
        return cache.computeIfAbsent(name, n -> load("prompts/" + n + ".md"));
    }

    private static String normalize(String version) {
        return "v2".equalsIgnoreCase(version) ? "v2" : "v1";
    }

    private String load(String path) {
        ClassPathResource resource = new ClassPathResource(path);
        try (InputStream in = resource.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Prompt template not found: " + path, e);
        }
    }
}
