package com.example.ai.vectorstore;

import com.example.ai.chat.llm.local.LocalEmbeddingModel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe in-memory vector index with cosine similarity search.
 */
public class InMemoryVectorStore implements KnowledgeVectorStore {

    private record Entry(String chunkId, Long documentId, String content, float[] vector, Map<String, Object> metadata) {
    }

    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();

    @Override
    public void upsert(String chunkId, Long documentId, String content, float[] vector, Map<String, Object> metadata) {
        entries.put(chunkId, new Entry(chunkId, documentId, content, vector, metadata == null ? Map.of() : Map.copyOf(metadata)));
    }

    @Override
    public void deleteByDocumentId(Long documentId) {
        entries.values().removeIf(e -> documentId != null && documentId.equals(e.documentId()));
    }

    @Override
    public List<VectorHit> search(float[] queryVector, int topK, double scoreThreshold) {
        return search(queryVector, topK, scoreThreshold, null);
    }

    @Override
    public List<VectorHit> search(float[] queryVector, int topK, double scoreThreshold, List<Long> documentIds) {
        if (documentIds != null && documentIds.isEmpty()) {
            return List.of();
        }
        List<VectorHit> hits = new ArrayList<>();
        for (Entry e : entries.values()) {
            if (documentIds != null && !documentIds.contains(e.documentId())) {
                continue;
            }
            double score = LocalEmbeddingModel.cosine(queryVector, e.vector());
            if (score >= scoreThreshold) {
                hits.add(new VectorHit(e.chunkId(), e.documentId(), e.content(), round(score), e.metadata()));
            }
        }
        hits.sort(Comparator.comparingDouble(VectorHit::score).reversed());
        if (hits.size() > topK) {
            return new ArrayList<>(hits.subList(0, topK));
        }
        return hits;
    }

    @Override
    public long count() {
        return entries.size();
    }

    @Override
    public void clear() {
        entries.clear();
    }

    @Override
    public String backend() {
        return "memory";
    }

    @Override
    public Map<String, Object> stats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("backend", backend());
        stats.put("vectors", entries.size());
        return stats;
    }

    private static double round(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }
}
