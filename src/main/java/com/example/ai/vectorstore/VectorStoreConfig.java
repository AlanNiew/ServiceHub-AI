package com.example.ai.vectorstore;

import com.example.ai.common.config.AppProperties;
import com.example.ai.embedding.EmbeddingService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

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
}
