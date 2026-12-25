package com.example.ai.knowledge;

import com.example.ai.audit.AuditService;
import com.example.ai.common.config.AppProperties;
import com.example.ai.embedding.EmbeddingService;
import com.example.ai.vectorstore.KnowledgeVectorStore;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;

class KnowledgeBootstrapRetryTest {

    @Test
    void failedSeedDocumentIsRetriedOnBootstrap() {
        KbBaseMapper baseMapper = mock(KbBaseMapper.class);
        KbDocumentMapper documentMapper = mock(KbDocumentMapper.class);
        KbChunkMapper chunkMapper = mock(KbChunkMapper.class);
        EmbeddingService embeddingService = mock(EmbeddingService.class);
        KnowledgeVectorStore vectorStore = mock(KnowledgeVectorStore.class);
        KnowledgeSearchService searchService = mock(KnowledgeSearchService.class);
        AuditService auditService = mock(AuditService.class);

        KbBase base = new KbBase();
        base.setId(1L);
        when(baseMapper.findById(1L)).thenReturn(base);
        KbDocument failed = new KbDocument();
        failed.setId(42L);
        failed.setBaseId(1L);
        failed.setTitle("Refund policy");
        failed.setStatus(KnowledgeService.STATUS_FAILED);
        when(documentMapper.findByTitle(1L, "Refund policy")).thenReturn(failed);
        when(documentMapper.findByHash(eq(1L), anyString())).thenReturn(failed);
        when(documentMapper.findById(42L)).thenReturn(failed);
        when(embeddingService.embedBatch(anyList()))
                .thenThrow(new IllegalStateException("Incorrect API key provided: sk-proj-12345678901234567890abcdef"))
                .thenReturn(List.of(new float[512]));

        KnowledgeService service = new KnowledgeService(baseMapper, documentMapper, chunkMapper, new TextChunker(),
                mock(DocumentParser.class), embeddingService, vectorStore, searchService, new AppProperties(), auditService);
        String content = "## Refund policy\nEligible requests are reviewed by a support agent.";

        service.ingestSeed("Refund policy", "refund.md", content, "v1", null, null, "refund");
        var result = service.ingestSeed("Refund policy", "refund.md", content, "v1", null, null, "refund");

        assertEquals(42L, result.id());
        verify(documentMapper, times(2)).updateForReprocess(eq(42L), eq("Refund policy"), eq("refund.md"), eq("md"),
                eq((long) content.getBytes(StandardCharsets.UTF_8).length), eq(KnowledgeService.STATUS_PROCESSING),
                eq(null), eq("v1"), eq(null), eq(null), eq("refund"), any(java.time.LocalDateTime.class));
        verify(embeddingService, times(2)).embedBatch(anyList());
        verify(documentMapper).updateStatus(eq(42L), eq(KnowledgeService.STATUS_FAILED), eq(0),
                eq("Incorrect API key provided: [REDACTED]"),
                any(java.time.LocalDateTime.class));
        verify(documentMapper).updateStatus(eq(42L), eq(KnowledgeService.STATUS_PUBLISHED), eq(1), eq(null),
                any(java.time.LocalDateTime.class));
        verify(searchService, times(2)).invalidateCache();
        verify(auditService).log("KB_DOCUMENT_UPLOAD", "kb_document", "42",
                "知识文档处理失败：Incorrect API key provided: [REDACTED]", "FAILED");
    }
}
