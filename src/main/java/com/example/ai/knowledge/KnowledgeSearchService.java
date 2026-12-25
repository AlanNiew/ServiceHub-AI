package com.example.ai.knowledge;

import com.example.ai.common.cache.CacheStore;
import com.example.ai.common.config.AppProperties;
import com.example.ai.common.exception.BizException;
import com.example.ai.common.util.JsonUtils;
import com.example.ai.embedding.EmbeddingService;
import com.example.ai.vectorstore.KnowledgeVectorStore;
import com.example.ai.vectorstore.VectorHit;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Knowledge retrieval with a versioned result cache. Any write to the knowledge base
 * bumps the version key so previously cached searches are naturally invalidated.
 */
@Service
@RequiredArgsConstructor
public class KnowledgeSearchService {

    private static final String VERSION_KEY = "kb:search:version";
    private static final Duration CACHE_TTL = Duration.ofMinutes(10);

    private final EmbeddingService embeddingService;
    private final KnowledgeVectorStore vectorStore;
    private final KbDocumentMapper documentMapper;
    private final KbBaseMapper baseMapper;
    private final CacheStore cacheStore;
    private final AppProperties properties;

    private final AtomicLong cacheHits = new AtomicLong();
    private final AtomicLong cacheMisses = new AtomicLong();

    public record SearchOutcome(List<VectorHit> hits, boolean cacheHit, int topK, double threshold, long tookMs) {
    }

    private record CachedHit(String chunkId, Long documentId, String content, double score, Map<String, Object> metadata) {
        VectorHit toHit() {
            return new VectorHit(chunkId, documentId, content, score, metadata);
        }
    }

    public List<VectorHit> search(String query, Integer topK) {
        return searchWithMeta(query, topK).hits();
    }

    public SearchOutcome searchWithMeta(String query, Integer topK) {
        return searchWithMeta(query, topK, null);
    }

    public SearchOutcome searchWithMeta(String query, Integer topK, Long baseId) {
        if (!StringUtils.hasText(query)) {
            throw BizException.badRequest("检索问题不能为空");
        }
        if (baseId != null) {
            KbBase base = baseMapper.findById(baseId);
            if (base == null) {
                throw BizException.notFound("知识库不存在");
            }
            if (!Boolean.TRUE.equals(base.getEnabled())) {
                throw BizException.badRequest("知识库已停用");
            }
        }
        int k = topK == null || topK <= 0 ? Math.max(1, properties.getVector().getTopK()) : Math.min(topK, 20);
        double threshold = properties.getVector().getScoreThreshold();
        String normalizedQuery = query.trim();
        long start = System.currentTimeMillis();

        String version = cacheStore.get(VERSION_KEY).orElse("0");
        String cacheKey = "kb:search:" + version + ":" + sha256(normalizedQuery + "|" + k + "|" + threshold
                + "|base=" + (baseId == null ? "all" : baseId));
        Optional<String> cached = cacheStore.get(cacheKey);
        if (cached.isPresent()) {
            try {
                List<CachedHit> cachedHits = JsonUtils.fromJson(cached.get(), new TypeReference<List<CachedHit>>() {
                });
                if (cachedHits != null) {
                    cacheHits.incrementAndGet();
                    List<VectorHit> hits = cachedHits.stream().map(CachedHit::toHit).toList();
                    return new SearchOutcome(hits, true, k, threshold, System.currentTimeMillis() - start);
                }
            } catch (Exception ignored) {
                // corrupt cache entry -> fall through and recompute
            }
        }

        cacheMisses.incrementAndGet();
        float[] queryVector = embeddingService.embed(normalizedQuery);
        List<Long> documentIds = baseId == null ? null : documentMapper.findPublishedIdsByBaseId(baseId);
        List<VectorHit> hits = vectorStore.search(queryVector, k, threshold, documentIds);
        try {
            List<CachedHit> toCache = hits.stream()
                    .map(h -> new CachedHit(h.chunkId(), h.documentId(), h.content(), h.score(), h.metadata()))
                    .toList();
            cacheStore.put(cacheKey, JsonUtils.toJson(toCache), CACHE_TTL);
        } catch (Exception ignored) {
            // caching is best-effort
        }
        return new SearchOutcome(hits, false, k, threshold, System.currentTimeMillis() - start);
    }

    /**
     * Invalidates all cached search results by bumping the version component of cache keys.
     */
    public void invalidateCache() {
        cacheStore.increment(VERSION_KEY, Duration.ofDays(3650));
    }

    public Map<String, Object> cacheStats() {
        long hits = cacheHits.get();
        long misses = cacheMisses.get();
        long requests = hits + misses;
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("hits", hits);
        stats.put("misses", misses);
        stats.put("requests", requests);
        stats.put("hitRate", requests == 0 ? 0.0 : Math.round(hits * 10000.0 / requests) / 10000.0);
        return stats;
    }

    public long cacheHits() {
        return cacheHits.get();
    }

    public long cacheMisses() {
        return cacheMisses.get();
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
