package com.example.ai.vectorstore;

import java.util.Map;

public record VectorHit(String chunkId, Long documentId, String content, double score, Map<String, Object> metadata) {

    public String metaString(String key) {
        if (metadata == null) {
            return null;
        }
        Object v = metadata.get(key);
        return v == null ? null : String.valueOf(v);
    }
}
