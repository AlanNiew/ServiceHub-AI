package com.example.ai.vectorstore;

import java.util.Map;

public record VectorPoint(String chunkId, Long documentId, String content, float[] vector,
                          Map<String, Object> metadata) {
}
