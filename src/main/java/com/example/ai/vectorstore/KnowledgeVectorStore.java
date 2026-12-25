package com.example.ai.vectorstore;

import java.util.List;
import java.util.Map;

/**
 * Vector store abstraction: in-memory (default) or Qdrant (plug-in backend).
 */
public interface KnowledgeVectorStore {

    void upsert(String chunkId, Long documentId, String content, float[] vector, Map<String, Object> metadata);

    void deleteByDocumentId(Long documentId);

    List<VectorHit> search(float[] queryVector, int topK, double scoreThreshold);

    long count();

    void clear();

    String backend();

    Map<String, Object> stats();
}
