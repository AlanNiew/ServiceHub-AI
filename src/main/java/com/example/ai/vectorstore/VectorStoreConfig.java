package com.example.ai.vectorstore;

import com.example.ai.common.config.AppProperties;
import com.example.ai.embedding.EmbeddingService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
@RequiredArgsConstructor
public class VectorStoreConfig {

    private final AppProperties props;
    private final EmbeddingService embeddingService;

    @Bean
    public KnowledgeVectorStore knowledgeVectorStore() {
        if ("qdrant".equalsIgnoreCase(props.getVector().getStore())) {
            return new QdrantVectorStore(props.getVector().getQdrantUrl(), props.getVector().getQdrantApiKey(),
                    props.getVector().getCollection(), embeddingService.dimensions());
        }
        return new InMemoryVectorStore();
    }

    @Bean
    @ConditionalOnProperty(name = "app.vector.store", havingValue = "qdrant")
    public HealthIndicator qdrantHealthIndicator() {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(1));
        RestClient client = RestClient.builder().baseUrl(props.getVector().getQdrantUrl())
                .requestFactory(requestFactory).build();
        return new QdrantHealthIndicator(client);
    }
}
