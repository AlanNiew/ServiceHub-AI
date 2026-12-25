package com.example.ai.vectorstore;

import lombok.extern.slf4j.Slf4j;
import com.example.ai.common.util.SensitiveMasker;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Qdrant-backed vector store using the REST API (collection created lazily).
 * Enabled with {@code app.vector.store=qdrant}.
 */
@Slf4j
public class QdrantVectorStore implements KnowledgeVectorStore {

    private final RestClient client;
    private final String collection;
    private final int dimensions;
    private volatile boolean collectionReady = false;

    public QdrantVectorStore(String baseUrl, String apiKey, String collection, int dimensions) {
        this.collection = collection;
        this.dimensions = dimensions;
        RestClient.Builder builder = RestClient.builder().baseUrl(baseUrl);
        if (apiKey != null && !apiKey.isBlank()) {
            builder.defaultHeader("api-key", apiKey);
        }
        this.client = builder.build();
    }

    private synchronized void ensureCollection() {
        if (collectionReady) {
            return;
        }
        try {
            client.get().uri("/collections/{c}", collection).retrieve().toBodilessEntity();
        } catch (Exception notFound) {
            Map<String, Object> body = Map.of("vectors", Map.of("size", dimensions, "distance", "Cosine"));
            client.put().uri("/collections/{c}", collection).contentType(MediaType.APPLICATION_JSON).body(body)
                    .retrieve().toBodilessEntity();
            log.info("Created Qdrant collection {} (dim={})", collection, dimensions);
        }
        collectionReady = true;
    }

    @Override
    public void upsert(String chunkId, Long documentId, String content, float[] vector, Map<String, Object> metadata) {
        upsertBatch(List.of(new VectorPoint(chunkId, documentId, content, vector, metadata)));
    }

    @Override
    public void upsertBatch(List<VectorPoint> points) {
        if (points == null || points.isEmpty()) {
            return;
        }
        ensureCollection();
        List<Map<String, Object>> qdrantPoints = new ArrayList<>(points.size());
        for (VectorPoint point : points) {
            Map<String, Object> payload = new LinkedHashMap<>();
            if (point.metadata() != null) {
                payload.putAll(point.metadata());
            }
            payload.put("chunkId", point.chunkId());
            payload.put("documentId", point.documentId());
            payload.put("content", point.content());
            Map<String, Object> qdrantPoint = new LinkedHashMap<>();
            qdrantPoint.put("id", UUID.nameUUIDFromBytes(point.chunkId().getBytes(StandardCharsets.UTF_8)).toString());
            qdrantPoint.put("vector", toList(point.vector()));
            qdrantPoint.put("payload", payload);
            qdrantPoints.add(qdrantPoint);
        }
        client.put().uri("/collections/{c}/points?wait=true", collection).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("points", qdrantPoints)).retrieve().toBodilessEntity();
    }

    @Override
    public void deleteByDocumentId(Long documentId) {
        ensureCollection();
        Map<String, Object> filter = Map.of("must", List.of(Map.of("key", "documentId", "match", Map.of("value", documentId))));
        client.post().uri("/collections/{c}/points/delete?wait=true", collection).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("filter", filter)).retrieve().toBodilessEntity();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<VectorHit> search(float[] queryVector, int topK, double scoreThreshold) {
        return search(queryVector, topK, scoreThreshold, null);
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<VectorHit> search(float[] queryVector, int topK, double scoreThreshold, List<Long> documentIds) {
        if (documentIds != null && documentIds.isEmpty()) {
            return List.of();
        }
        ensureCollection();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("vector", toList(queryVector));
        body.put("limit", topK);
        body.put("with_payload", true);
        body.put("score_threshold", scoreThreshold);
        if (documentIds != null) {
            body.put("filter", Map.of("must", List.of(Map.of("key", "documentId",
                    "match", Map.of("any", documentIds)))));
        }
        Map<String, Object> response = client.post().uri("/collections/{c}/points/search", collection)
                .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(Map.class);
        List<VectorHit> hits = new ArrayList<>();
        if (response == null || !(response.get("result") instanceof List<?> result)) {
            return hits;
        }
        for (Object item : result) {
            if (!(item instanceof Map<?, ?> m)) {
                continue;
            }
            Map<String, Object> payload = m.get("payload") instanceof Map<?, ?> p ? (Map<String, Object>) p : Map.of();
            String chunkId = payload.get("chunkId") == null ? String.valueOf(m.get("id")) : String.valueOf(payload.get("chunkId"));
            Long documentId = toLong(payload.get("documentId"));
            String content = payload.get("content") == null ? "" : String.valueOf(payload.get("content"));
            double score = m.get("score") instanceof Number n ? n.doubleValue() : 0.0;
            Map<String, Object> metadata = new LinkedHashMap<>(payload);
            metadata.remove("chunkId");
            metadata.remove("content");
            metadata.remove("documentId");
            hits.add(new VectorHit(chunkId, documentId, content, Math.round(score * 10000.0) / 10000.0, metadata));
        }
        return hits;
    }

    @Override
    public long count() {
        ensureCollection();
        Map<String, Object> response = client.post().uri("/collections/{c}/points/count", collection)
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("exact", true)).retrieve().body(Map.class);
        if (response != null && response.get("result") instanceof Map<?, ?> r && r.get("count") instanceof Number n) {
            return n.longValue();
        }
        return 0;
    }

    @Override
    public void clear() {
        try {
            client.delete().uri("/collections/{c}", collection).retrieve().toBodilessEntity();
        } catch (Exception e) {
            log.debug("Delete Qdrant collection failed: {}", SensitiveMasker.maskAndTruncate(e.getMessage(), 300));
        }
        collectionReady = false;
    }

    @Override
    public String backend() {
        return "qdrant";
    }

    @Override
    public Map<String, Object> stats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("backend", backend());
        stats.put("collection", collection);
        try {
            stats.put("vectors", count());
        } catch (Exception e) {
            stats.put("vectors", -1);
            stats.put("error", SensitiveMasker.maskAndTruncate(e.getMessage(), 300));
        }
        return stats;
    }

    private static List<Float> toList(float[] vector) {
        List<Float> list = new ArrayList<>(vector.length);
        for (float v : vector) {
            list.add(v);
        }
        return list;
    }

    private static Long toLong(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(v.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
