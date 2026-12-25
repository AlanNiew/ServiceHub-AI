package com.example.ai.vectorstore;

import java.util.List;
import java.util.Map;

/**
 * Vector store abstraction: in-memory (default) or Qdrant (plug-in backend).
 */
public interface KnowledgeVectorStore {

    void upsert(String chunkId, Long documentId, String content, float[] vector, Map<String, Object> metadata);

    default void upsertBatch(List<VectorPoint> points) {
        if (points == null) {
            return;
        }
        for (VectorPoint point : points) {
            upsert(point.chunkId(), point.documentId(), point.content(), point.vector(), point.metadata());
        }
    }

    void deleteByDocumentId(Long documentId);

    List<VectorHit> search(float[] queryVector, int topK, double scoreThreshold);

    List<VectorHit> search(float[] queryVector, int topK, double scoreThreshold, List<Long> documentIds);

    long count();

    void clear();

    String backend();

    Map<String, Object> stats();
}
