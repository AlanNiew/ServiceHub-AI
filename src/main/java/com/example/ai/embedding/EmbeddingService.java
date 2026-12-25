package com.example.ai.embedding;

import com.example.ai.common.trace.TraceContext;
import com.example.ai.monitor.AiCallRecorder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Embedding facade with timing/token logging. Works with local hashing embeddings or OpenAI embeddings.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmbeddingService {

    private final EmbeddingModel embeddingModel;
    private final AiCallRecorder recorder;

    public float[] embed(String text) {
        List<float[]> result = embedBatch(List.of(text == null ? "" : text));
        return result.get(0);
    }

    public List<float[]> embedBatch(List<String> texts) {
        long start = System.currentTimeMillis();
        String traceId = TraceContext.currentTraceId();
        try {
            EmbeddingResponse response = embeddingModel.call(new org.springframework.ai.embedding.EmbeddingRequest(texts, null));
            List<float[]> vectors = new ArrayList<>();
            List<org.springframework.ai.embedding.Embedding> results = response.getResults();
            for (int i = 0; i < texts.size(); i++) {
                float[] vector = null;
                for (org.springframework.ai.embedding.Embedding e : results) {
                    if (e.getIndex() != null && e.getIndex() == i) {
                        vector = e.getOutput();
                        break;
                    }
                }
                if (vector == null && i < results.size()) {
                    vector = results.get(i).getOutput();
                }
                vectors.add(vector == null ? new float[dimensions()] : vector);
            }
            long duration = System.currentTimeMillis() - start;
            int estimatedTokens = texts.stream().mapToInt(t -> t == null ? 0 : t.length() / 2 + 1).sum();
            recorder.record(traceId, null, "EMBEDDING", null, estimatedTokens, 0, duration, "SUCCESS", null);
            return vectors;
        } catch (RuntimeException e) {
            long duration = System.currentTimeMillis() - start;
            recorder.record(traceId, null, "EMBEDDING", null, 0, 0, duration, "FAILED", e.getMessage());
            throw e;
        }
    }

    public int dimensions() {
        return embeddingModel.dimensions();
    }
}
