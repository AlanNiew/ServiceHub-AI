package com.example.ai.knowledge;

import com.example.ai.common.api.ApiResponse;
import com.example.ai.common.api.PageResult;
import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.common.security.SecurityUtils;
import com.example.ai.knowledge.dto.CreateKnowledgeBaseRequest;
import com.example.ai.knowledge.dto.DocumentDetailView;
import com.example.ai.knowledge.dto.DocumentView;
import com.example.ai.knowledge.dto.EnabledRequest;
import com.example.ai.knowledge.dto.KnowledgeBaseView;
import com.example.ai.knowledge.dto.MetadataRequest;
import com.example.ai.knowledge.dto.SearchResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import jakarta.validation.Valid;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Knowledge base management and retrieval endpoints.
 */
@RestController
@RequestMapping("/api/knowledge")
@RequiredArgsConstructor
public class KnowledgeController {

    private final KnowledgeService knowledgeService;

    @GetMapping("/bases")
    public ApiResponse<List<KnowledgeBaseView>> listBases() {
        return ApiResponse.ok(knowledgeService.listBases());
    }

    @PostMapping("/bases")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<KnowledgeBaseView> createBase(@Valid @RequestBody CreateKnowledgeBaseRequest request) {
        return ApiResponse.ok(knowledgeService.createBase(request));
    }

    @GetMapping("/documents")
    public ApiResponse<PageResult<DocumentView>> list(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(knowledgeService.list(baseId, status, keyword, page, size));
    }

    @GetMapping("/documents/{id}")
    public ApiResponse<DocumentDetailView> detail(@PathVariable Long id) {
        return ApiResponse.ok(knowledgeService.detail(id));
    }

    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<DocumentView> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String version,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveAt,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiresAt,
            @RequestParam(required = false) String docType,
            @RequestParam(required = false) Long baseId) {
        AuthPrincipal principal = SecurityUtils.currentUser();
        return ApiResponse.ok(knowledgeService.upload(file, title, version, effectiveAt, expiresAt, docType, baseId,
                principal.id()));
    }

    @PutMapping("/documents/{id}/metadata")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<DocumentView> updateMetadata(@PathVariable Long id, @RequestBody MetadataRequest request) {
        return ApiResponse.ok(knowledgeService.updateMeta(id, request));
    }

    @PostMapping("/documents/{id}/reindex")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<DocumentView> reindex(@PathVariable Long id) {
        return ApiResponse.ok(knowledgeService.reindex(id));
    }

    @PatchMapping("/documents/{id}/enabled")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<DocumentView> updateEnabled(@PathVariable Long id, @RequestBody EnabledRequest request) {
        return ApiResponse.ok(knowledgeService.updateEnabled(id, request == null ? null : request.enabled()));
    }

    @DeleteMapping("/documents/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        knowledgeService.delete(id);
        return ApiResponse.ok();
    }

    @GetMapping("/search")
    public ApiResponse<SearchResponse> search(@RequestParam("query") String query,
                                              @RequestParam(required = false) Integer topK,
                                              @RequestParam(required = false) Long baseId) {
        return ApiResponse.ok(knowledgeService.search(query, topK, baseId));
    }

    @GetMapping("/stats")
    public ApiResponse<Map<String, Object>> stats() {
        return ApiResponse.ok(knowledgeService.stats());
    }
}
