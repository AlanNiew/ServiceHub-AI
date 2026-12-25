package com.example.ai.common.config;

import com.example.ai.chat.llm.local.LocalChatModel;
import com.example.ai.chat.llm.local.LocalEmbeddingModel;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.document.MetadataMode;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.support.RetryTemplate;

/**
 * Wires the ChatModel / EmbeddingModel according to app.ai.provider and app.embedding.provider.
 * "local" uses deterministic offline implementations; "openai" uses the Spring AI OpenAI client.
 * Retries and timeouts are handled by LlmInvoker so the RetryTemplate here is intentionally single-attempt.
 */
@Configuration
public class AiClientConfig {

    @Bean
    public ChatModel chatModel(AppProperties props) {
        if ("openai".equalsIgnoreCase(props.getAi().getProvider())) {
            OpenAiApi api = OpenAiApi.builder()
                    .baseUrl(props.getAi().getBaseUrl())
                    .apiKey(props.getAi().getApiKey())
                    .build();
            OpenAiChatOptions options = OpenAiChatOptions.builder()
                    .model(props.getAi().getModel())
                    .temperature(props.getAi().getTemperature())
                    .maxTokens(props.getAi().getMaxTokens())
                    .build();
            return OpenAiChatModel.builder()
                    .openAiApi(api)
                    .defaultOptions(options)
                    .toolCallingManager(ToolCallingManager.builder().build())
                    .retryTemplate(singleAttemptRetry())
                    .observationRegistry(ObservationRegistry.NOOP)
                    .build();
        }
        return new LocalChatModel();
    }

    @Bean
    public ChatClient chatClient(ChatModel chatModel) {
        return ChatClient.builder(chatModel).build();
    }

    @Bean
    public EmbeddingModel embeddingModel(AppProperties props) {
        if ("openai".equalsIgnoreCase(props.getEmbedding().getProvider())) {
            OpenAiApi api = OpenAiApi.builder()
                    .baseUrl(props.getAi().getBaseUrl())
                    .apiKey(props.getAi().getApiKey())
                    .build();
            OpenAiEmbeddingOptions options = OpenAiEmbeddingOptions.builder()
                    .model(props.getEmbedding().getModel())
                    .dimensions(props.getEmbedding().getDimensions())
                    .build();
            return new OpenAiEmbeddingModel(api, MetadataMode.EMBED, options, singleAttemptRetry(), ObservationRegistry.NOOP);
        }
        return new LocalEmbeddingModel(props.getEmbedding().getDimensions());
    }

    private static RetryTemplate singleAttemptRetry() {
        return RetryTemplate.builder().maxAttempts(1).fixedBackoff(10).build();
    }
}
