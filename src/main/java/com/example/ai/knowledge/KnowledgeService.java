package com.example.ai.knowledge;

import com.example.ai.audit.AuditService;
import com.example.ai.common.api.PageResult;
import com.example.ai.common.config.AppProperties;
import com.example.ai.common.exception.BizException;
import com.example.ai.embedding.EmbeddingService;
import com.example.ai.knowledge.dto.ChunkView;
import com.example.ai.knowledge.dto.CreateKnowledgeBaseRequest;
import com.example.ai.knowledge.dto.DocumentDetailView;
import com.example.ai.knowledge.dto.DocumentView;
import com.example.ai.knowledge.dto.KnowledgeBaseView;
import com.example.ai.knowledge.dto.MetadataRequest;
import com.example.ai.knowledge.dto.SearchHitView;
import com.example.ai.knowledge.dto.SearchResponse;
import com.example.ai.vectorstore.KnowledgeVectorStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Knowledge base ingestion, lifecycle and retrieval orchestration.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeService {

    public static final long DEFAULT_BASE_ID = 1L;
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_PUBLISHED = "PUBLISHED";
    public static final String STATUS_FAILED = "FAILED";
    private static final Set<String> ALLOWED_TYPES = Set.of("txt", "md", "pdf");
    private static final int MAX_PDF_PAGES = 200;

    private final KbBaseMapper baseMapper;
    private final KbDocumentMapper documentMapper;
    private final KbChunkMapper chunkMapper;
    private final TextChunker textChunker;
    private final DocumentParser documentParser;
    private final EmbeddingService embeddingService;
    private final KnowledgeVectorStore vectorStore;
    private final KnowledgeSearchService searchService;
    private final AppProperties properties;
    private final AuditService auditService;

    // ------------------------------------------------------------------ upload

    @Transactional
    public DocumentView upload(MultipartFile file, String title, String version, LocalDate effectiveAt,
                               LocalDate expiresAt, String docType, Long baseId, Long userId) {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("请选择要上传的文档文件");
        }
        long maxBytes = properties.getKnowledge().getMaxDocumentSizeBytes();
        if (file.getSize() > maxBytes) {
            throw BizException.badRequest("文件大小超过限制（最大 " + (maxBytes / 1024 / 1024) + "MB）");
        }
        String filename = sanitizeFilename(file.getOriginalFilename());
        String fileType = extension(filename);
        if (!ALLOWED_TYPES.contains(fileType)) {
            throw BizException.badRequest("不支持的文件类型，仅支持 TXT / Markdown / PDF");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw BizException.badRequest("读取上传文件失败");
        }
        String text = parseText(bytes, fileType);
        KbBase base = resolveBase(baseId);
        return createAndProcess(base.getId(), filename, fileType, bytes.length, sha256(bytes), text, title, version,
                effectiveAt, expiresAt, docType, userId);
    }

    public List<KnowledgeBaseView> listBases() {
        return baseMapper.findAll().stream().map(KnowledgeBaseView::from).toList();
    }

    @Transactional
    public KnowledgeBaseView createBase(CreateKnowledgeBaseRequest request) {
        if (request == null || !StringUtils.hasText(request.name())) {
            throw BizException.badRequest("知识库名称不能为空");
        }
        String name = request.name().trim();
        if (baseMapper.findByName(name) != null) {
            throw BizException.conflict("知识库名称已存在");
        }
        KbBase base = new KbBase();
        base.setName(name);
        base.setDescription(StringUtils.hasText(request.description()) ? request.description().trim() : null);
        base.setEnabled(true);
        base.setCreatedAt(LocalDateTime.now());
        try {
            baseMapper.insert(base);
        } catch (DuplicateKeyException e) {
            throw BizException.conflict("知识库名称已存在");
        }
        return KnowledgeBaseView.from(baseMapper.findById(base.getId()));
    }

    /**
     * Idempotent ingestion used by the bootstrap seeder. Skips when a document with the same title exists.
     */
    @Transactional
    public DocumentView ingestSeed(String title, String filename, String content, String version,
                                   LocalDate effectiveAt, LocalDate expiresAt, String docType) {
        KbBase base = ensureBase();
        KbDocument existing = documentMapper.findByTitle(base.getId(), title);
        if (existing != null) {
            return DocumentView.from(existing);
        }
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        try {
            return createAndProcess(base.getId(), filename, "md", bytes.length, sha256(bytes), content, title,
                    version, effectiveAt, expiresAt, docType, null);
        } catch (BizException e) {
            // Same content already ingested under another title -> treat as idempotent skip
            if ("CONFLICT".equals(e.getErrorCode())) {
                log.info("Seed document skipped (duplicate content): {}", title);
                return null;
            }
            throw e;
        }
    }

    private DocumentView createAndProcess(Long baseId, String filename, String fileType, long fileSize, String hash,
                                          String text, String title, String version, LocalDate effectiveAt,
                                          LocalDate expiresAt, String docType, Long userId) {
        if (!StringUtils.hasText(text)) {
            throw BizException.badRequest("文档解析失败：未提取到有效文本");
        }
        KbDocument existing = documentMapper.findByHash(baseId, hash);
        if (existing != null && !STATUS_FAILED.equals(existing.getStatus())) {
            throw BizException.conflict("相同内容的文档已存在");
        }
        LocalDateTime now = LocalDateTime.now();
        String resolvedTitle = StringUtils.hasText(title) ? title.trim() : stripExtension(filename);
        KbDocument doc;
        if (existing != null) {
            doc = existing;
            vectorStore.deleteByDocumentId(doc.getId());
            chunkMapper.deleteByDocumentId(doc.getId());
            documentMapper.updateForReprocess(doc.getId(), resolvedTitle, filename, fileType, fileSize,
                    STATUS_PROCESSING, userId, version, effectiveAt, expiresAt, docType, now);
        } else {
            doc = new KbDocument();
            doc.setBaseId(baseId);
            doc.setTitle(resolvedTitle);
            doc.setFilename(filename);
            doc.setFileType(fileType);
            doc.setFileSize(fileSize);
            doc.setContentHash(hash);
            doc.setStatus(STATUS_PROCESSING);
            doc.setEnabled(true);
            doc.setChunkCount(0);
            doc.setUploadedBy(userId);
            doc.setVersion(version);
            doc.setEffectiveAt(effectiveAt);
            doc.setExpiresAt(expiresAt);
            doc.setDocType(docType);
            doc.setCreatedAt(now);
            doc.setUpdatedAt(now);
            documentMapper.insert(doc);
        }

        boolean failed = false;
        String error = null;
        try {
            indexChunks(doc, text, now);
            auditService.log("KB_DOCUMENT_UPLOAD", "kb_document", String.valueOf(doc.getId()),
                    "上传并发布知识文档：" + resolvedTitle);
        } catch (Exception e) {
            failed = true;
            error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            log.warn("Knowledge document processing failed: id={}, title={}, error={}", doc.getId(), resolvedTitle, error);
            try {
                vectorStore.deleteByDocumentId(doc.getId());
            } catch (Exception ignored) {
                // best-effort cleanup
            }
            chunkMapper.deleteByDocumentId(doc.getId());
            documentMapper.updateStatus(doc.getId(), STATUS_FAILED, 0, truncate(error, 480), LocalDateTime.now());
            auditService.log("KB_DOCUMENT_UPLOAD", "kb_document", String.valueOf(doc.getId()),
                    "知识文档处理失败：" + truncate(error, 200), "FAILED");
        }
        searchService.invalidateCache();
        if (failed) {
            log.info("Document {} marked FAILED: {}", doc.getId(), error);
        }
        return DocumentView.from(documentMapper.findById(doc.getId()));
    }

    private void indexChunks(KbDocument doc, String text, LocalDateTime now) {
        int chunkSize = properties.getRag().getChunkSize();
        int overlap = properties.getRag().getChunkOverlap();
        List<TextChunker.Chunk> chunks = textChunker.chunk(text, chunkSize, overlap);
        if (chunks.isEmpty()) {
            throw new IllegalStateException("文档内容无法切分为有效文本分块");
        }
        int index = 0;
        for (TextChunker.Chunk chunk : chunks) {
            String vectorId = "doc_" + doc.getId() + "_chunk_" + index;
            float[] vector = embeddingService.embed(chunk.section() + "\n" + chunk.content());
            vectorStore.upsert(vectorId, doc.getId(), chunk.content(), vector, buildMetadata(doc, chunk.section(), index));
            KbChunk kc = new KbChunk();
            kc.setDocumentId(doc.getId());
            kc.setChunkIndex(index);
            kc.setSection(chunk.section());
            kc.setContent(chunk.content());
            kc.setCharCount(chunk.content().length());
            kc.setVectorId(vectorId);
            kc.setCreatedAt(now);
            chunkMapper.insert(kc);
            index++;
        }
        documentMapper.updateStatus(doc.getId(), STATUS_PUBLISHED, chunks.size(), null, LocalDateTime.now());
    }

    // ------------------------------------------------------------------ reindex / lifecycle

    @Transactional
    public DocumentView reindex(Long docId) {
        KbDocument doc = requireDocument(docId);
        List<KbChunk> chunks = chunkMapper.findByDocumentId(docId);
        if (chunks.isEmpty()) {
            throw BizException.badRequest("文档没有可索引的分块，请重新上传文档");
        }
        LocalDateTime now = LocalDateTime.now();
        vectorStore.deleteByDocumentId(docId);
        for (KbChunk kc : chunks) {
            String vectorId = StringUtils.hasText(kc.getVectorId()) ? kc.getVectorId() : "doc_" + docId + "_chunk_" + kc.getChunkIndex();
            float[] vector = embeddingService.embed(nullToEmpty(kc.getSection()) + "\n" + kc.getContent());
            vectorStore.upsert(vectorId, docId, kc.getContent(), vector, buildMetadata(doc, kc.getSection(), kc.getChunkIndex()));
        }
        documentMapper.updateStatus(docId, STATUS_PUBLISHED, chunks.size(), null, now);
        documentMapper.updateEnabled(docId, true, now);
        searchService.invalidateCache();
        auditService.log("KB_DOCUMENT_REINDEX", "kb_document", String.valueOf(docId), "重建文档向量索引：" + doc.getTitle());
        return DocumentView.from(requireDocument(docId));
    }

    /**
     * Rebuilds the vector index from published relational chunks if the vector store is empty
     * or its count no longer matches the enabled published chunk count. This recovers local
     * in-memory indexes after an application restart and repairs incomplete persistent indexes.
     *
     * @return the number of vectors restored, or zero when the index was already consistent
     */
    public int restorePublishedVectors() {
        List<KbDocument> documents = documentMapper.findPublished();
        List<KbChunk> indexedChunks = documents.stream()
                .flatMap(doc -> chunkMapper.findByDocumentId(doc.getId()).stream())
                .toList();
        if (vectorStore.count() == indexedChunks.size()) {
            return 0;
        }
        vectorStore.clear();
        for (KbDocument doc : documents) {
            for (KbChunk chunk : chunkMapper.findByDocumentId(doc.getId())) {
                String vectorId = StringUtils.hasText(chunk.getVectorId())
                        ? chunk.getVectorId() : "doc_" + doc.getId() + "_chunk_" + chunk.getChunkIndex();
                float[] vector = embeddingService.embed(nullToEmpty(chunk.getSection()) + "\n" + chunk.getContent());
                vectorStore.upsert(vectorId, doc.getId(), chunk.getContent(),
                        vector, buildMetadata(doc, chunk.getSection(), chunk.getChunkIndex()));
            }
        }
        searchService.invalidateCache();
        return indexedChunks.size();
    }

    @Transactional
    public DocumentView updateEnabled(Long docId, Boolean enabled) {
        KbDocument doc = requireDocument(docId);
        if (enabled == null) {
            throw BizException.badRequest("enabled 不能为空");
        }
        boolean target = enabled;
        LocalDateTime now = LocalDateTime.now();
        if (target) {
            if (!STATUS_PUBLISHED.equals(doc.getStatus())) {
                throw BizException.badRequest("仅已发布状态的文档可以启用");
            }
            List<KbChunk> chunks = chunkMapper.findByDocumentId(docId);
            if (chunks.isEmpty()) {
                throw BizException.badRequest("文档没有可索引的分块，请先重建索引");
            }
            vectorStore.deleteByDocumentId(docId);
            for (KbChunk kc : chunks) {
                String vectorId = StringUtils.hasText(kc.getVectorId()) ? kc.getVectorId() : "doc_" + docId + "_chunk_" + kc.getChunkIndex();
                float[] vector = embeddingService.embed(nullToEmpty(kc.getSection()) + "\n" + kc.getContent());
                vectorStore.upsert(vectorId, docId, kc.getContent(), vector, buildMetadata(doc, kc.getSection(), kc.getChunkIndex()));
            }
        } else {
            vectorStore.deleteByDocumentId(docId);
        }
        documentMapper.updateEnabled(docId, target, now);
        searchService.invalidateCache();
        auditService.log(target ? "KB_DOCUMENT_ENABLE" : "KB_DOCUMENT_DISABLE", "kb_document", String.valueOf(docId),
                (target ? "启用" : "停用") + "知识文档：" + doc.getTitle());
        return DocumentView.from(requireDocument(docId));
    }

    @Transactional
    public DocumentView updateMeta(Long docId, MetadataRequest request) {
        KbDocument doc = requireDocument(docId);
        if (request == null) {
            throw BizException.badRequest("请求体不能为空");
        }
        String title = StringUtils.hasText(request.title()) ? request.title().trim() : doc.getTitle();
        String version = request.version() != null ? request.version() : doc.getVersion();
        LocalDate effectiveAt = request.effectiveAt() != null ? request.effectiveAt() : doc.getEffectiveAt();
        LocalDate expiresAt = request.expiresAt() != null ? request.expiresAt() : doc.getExpiresAt();
        String docType = request.docType() != null ? request.docType() : doc.getDocType();
        if (effectiveAt != null && expiresAt != null && expiresAt.isBefore(effectiveAt)) {
            throw BizException.badRequest("失效日期不能早于生效日期");
        }
        LocalDateTime now = LocalDateTime.now();
        documentMapper.updateMeta(docId, title, version, effectiveAt, expiresAt, docType, now);
        KbDocument updated = requireDocument(docId);
        if (STATUS_PUBLISHED.equals(updated.getStatus()) && Boolean.TRUE.equals(updated.getEnabled())) {
            List<KbChunk> chunks = chunkMapper.findByDocumentId(docId);
            for (KbChunk kc : chunks) {
                String vectorId = StringUtils.hasText(kc.getVectorId()) ? kc.getVectorId() : "doc_" + docId + "_chunk_" + kc.getChunkIndex();
                float[] vector = embeddingService.embed(nullToEmpty(kc.getSection()) + "\n" + kc.getContent());
                vectorStore.upsert(vectorId, docId, kc.getContent(), vector, buildMetadata(updated, kc.getSection(), kc.getChunkIndex()));
            }
        }
        searchService.invalidateCache();
        auditService.log("KB_DOCUMENT_META", "kb_document", String.valueOf(docId), "更新文档元数据：" + title);
        return DocumentView.from(requireDocument(docId));
    }

    @Transactional
    public void delete(Long docId) {
        KbDocument doc = requireDocument(docId);
        vectorStore.deleteByDocumentId(docId);
        chunkMapper.deleteByDocumentId(docId);
        documentMapper.deleteById(docId);
        searchService.invalidateCache();
        auditService.log("KB_DOCUMENT_DELETE", "kb_document", String.valueOf(docId), "删除知识文档：" + doc.getTitle());
    }

    // ------------------------------------------------------------------ queries

    public PageResult<DocumentView> list(Long baseId, String status, String keyword, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.max(1, Math.min(size, 100));
        Long base = resolveBase(baseId).getId();
        String st = StringUtils.hasText(status) ? status.trim().toUpperCase(Locale.ROOT) : null;
        String kw = StringUtils.hasText(keyword) ? keyword.trim() : null;
        List<KbDocument> rows = documentMapper.selectPage(base, st, kw, (p - 1) * s, s);
        long total = documentMapper.countPage(base, st, kw);
        return PageResult.of(rows.stream().map(DocumentView::from).toList(), total, p, s);
    }

    public DocumentDetailView detail(Long docId) {
        KbDocument doc = requireDocument(docId);
        List<ChunkView> chunks = chunkMapper.findByDocumentId(docId).stream().map(ChunkView::from).toList();
        return new DocumentDetailView(DocumentView.from(doc), chunks);
    }

    public SearchResponse search(String query, Integer topK) {
        return search(query, topK, null);
    }

    public SearchResponse search(String query, Integer topK, Long baseId) {
        if (baseId != null) {
            resolveBase(baseId);
        }
        KnowledgeSearchService.SearchOutcome outcome = searchService.searchWithMeta(query, topK, baseId);
        List<SearchHitView> hits = outcome.hits().stream()
                .map(h -> new SearchHitView(h.documentId(), h.metaString("title"), h.metaString("section"),
                        h.metaString("version"), h.metaString("effectiveAt"), round4(h.score()), h.content()))
                .toList();
        return new SearchResponse(query, outcome.topK(), outcome.threshold(), vectorStore.backend(), hits.size(),
                outcome.tookMs(), outcome.cacheHit(), hits);
    }

    public Map<String, Object> stats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("bases", baseMapper.count());
        stats.put("documents", documentMapper.countAll());
        stats.put("published", documentMapper.countPublished());
        stats.put("total", documentMapper.countAll());
        stats.put("processing", documentMapper.countByStatus(STATUS_PROCESSING));
        stats.put("failed", documentMapper.countByStatus(STATUS_FAILED));
        stats.put("chunks", chunkMapper.countAll());
        stats.put("vectors", vectorStore.count());
        stats.put("vectorBackend", vectorStore.backend());
        stats.put("embeddingProvider", properties.getEmbedding().getProvider());
        stats.put("embeddingDimensions", embeddingService.dimensions());
        Map<String, Object> vs = new LinkedHashMap<>();
        vs.put("backend", vectorStore.backend());
        vs.put("vectors", vectorStore.count());
        vs.put("dimensions", embeddingService.dimensions());
        vs.put("topK", properties.getVector().getTopK());
        vs.put("scoreThreshold", properties.getVector().getScoreThreshold());
        vs.put("mode", properties.getEmbedding().getProvider());
        stats.put("vectorStore", vs);
        stats.put("searchCache", searchService.cacheStats());
        return stats;
    }

    public KbBase ensureBase() {
        KbBase base = baseMapper.findById(DEFAULT_BASE_ID);
        if (base == null) {
            KbBase created = new KbBase();
            created.setName("企业售后服务知识库");
            created.setDescription("退款、退货、物流、保修等售后服务政策与流程");
            created.setEnabled(true);
            created.setCreatedAt(LocalDateTime.now());
            baseMapper.insert(created);
            return baseMapper.findById(created.getId());
        }
        return base;
    }

    private KbBase resolveBase(Long baseId) {
        KbBase base = baseId == null ? ensureBase() : baseMapper.findById(baseId);
        if (base == null) {
            throw BizException.notFound("知识库不存在");
        }
        if (!Boolean.TRUE.equals(base.getEnabled())) {
            throw BizException.badRequest("知识库已停用");
        }
        return base;
    }

    // ------------------------------------------------------------------ helpers

    private KbDocument requireDocument(Long docId) {
        if (docId == null) {
            throw BizException.badRequest("文档ID不能为空");
        }
        KbDocument doc = documentMapper.findById(docId);
        if (doc == null) {
            throw BizException.notFound("知识文档不存在");
        }
        return doc;
    }

    private Map<String, Object> buildMetadata(KbDocument doc, String section, Integer chunkIndex) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("documentId", doc.getId());
        meta.put("title", doc.getTitle());
        meta.put("section", section == null ? "" : section);
        meta.put("version", doc.getVersion() == null ? "" : doc.getVersion());
        meta.put("effectiveAt", doc.getEffectiveAt() == null ? "" : doc.getEffectiveAt().toString());
        meta.put("expiresAt", doc.getExpiresAt() == null ? "" : doc.getExpiresAt().toString());
        meta.put("docType", doc.getDocType() == null ? "" : doc.getDocType());
        meta.put("chunkIndex", chunkIndex == null ? 0 : chunkIndex);
        meta.put("filename", doc.getFilename() == null ? "" : doc.getFilename());
        return meta;
    }

    private String parseText(byte[] bytes, String fileType) {
        try {
            if ("pdf".equals(fileType) && countPdfPages(bytes) > MAX_PDF_PAGES) {
                throw BizException.badRequest("PDF 页数超过限制（最大 " + MAX_PDF_PAGES + " 页）");
            }
            return documentParser.parse(bytes, fileType);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw BizException.badRequest("文档解析失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    private int countPdfPages(byte[] bytes) {
        try (org.apache.pdfbox.pdmodel.PDDocument document = org.apache.pdfbox.Loader.loadPDF(bytes)) {
            return document.getNumberOfPages();
        } catch (Exception e) {
            throw new IllegalStateException("PDF 文件损坏或无法解析");
        }
    }

    private static String sanitizeFilename(String original) {
        if (!StringUtils.hasText(original)) {
            return "document.txt";
        }
        String normalized = original.replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        String name = slash >= 0 ? normalized.substring(slash + 1) : normalized;
        name = name.replaceAll("[\\p{Cntrl}]", "").trim();
        return name.isEmpty() ? "document.txt" : name;
    }

    private static String extension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String stripExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot <= 0 ? filename : filename.substring(0, dot);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static double round4(double value) {
        return Math.round(value * 10000.0) / 10000.0;
    }

    private static String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
