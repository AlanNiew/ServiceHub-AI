package com.example.ai.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Central strongly-typed configuration for all {@code app.*} properties.
 */
@Data
@Component
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Security security = new Security();
    private DemoData demoData = new DemoData();
    private Ai ai = new Ai();
    private Embedding embedding = new Embedding();
    private Vector vector = new Vector();
    private Rag rag = new Rag();
    private Prompt prompt = new Prompt();
    private Agent agent = new Agent();
    private Aftersales aftersales = new Aftersales();
    private RateLimit rateLimit = new RateLimit();
    private Knowledge knowledge = new Knowledge();
    private Cache cache = new Cache();

    @Data
    public static class Security {
        private String jwtSecret;
        private int jwtExpirationMinutes = 120;
        private String jwtIssuer = "ai-customer-service";
    }

    @Data
    public static class DemoData {
        private boolean enabled = true;
    }

    @Data
    public static class Ai {
        private String provider = "local";
        private String model = "gpt-4o-mini";
        private String baseUrl = "https://api.openai.com";
        private String apiKey = "";
        private int timeoutSeconds = 30;
        private int maxRetries = 1;
        private double temperature = 0.2;
        private int maxHistoryMessages = 10;
        private int maxTokens = 1024;
    }

    @Data
    public static class Embedding {
        private String provider = "local";
        private String model = "text-embedding-3-small";
        private int dimensions = 512;
    }

    @Data
    public static class Vector {
        private String store = "memory";
        private String collection = "kb_chunks";
        private String qdrantUrl = "http://localhost:6333";
        private String qdrantApiKey = "";
        private int topK = 5;
        private double scoreThreshold = 0.16;
    }

    @Data
    public static class Rag {
        private int chunkSize = 500;
        private int chunkOverlap = 80;
        private int maxCitations = 5;
    }

    @Data
    public static class Prompt {
        private String agentVersion = "v1";
        private String ragVersion = "v1";
    }

    @Data
    public static class Agent {
        private int maxToolCalls = 8;
        private long toolTimeoutMs = 3000;
        private long pendingTtlSeconds = 600;
    }

    @Data
    public static class Aftersales {
        private int refundWindowDays = 7;
        private int refundWindowShipmentDays = 15;
        private int simulateFailureCount = 0;
    }

    @Data
    public static class RateLimit {
        private boolean enabled = true;
        private int chatPerMinute = 30;
        private int loginPerMinute = 20;
        private int ragPerMinute = 30;
    }

    @Data
    public static class Knowledge {
        private boolean bootstrap = true;
        private long maxDocumentSizeBytes = 5 * 1024 * 1024L;
    }

    @Data
    public static class Cache {
        private String type = "memory";
    }
}
