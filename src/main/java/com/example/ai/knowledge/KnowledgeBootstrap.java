package com.example.ai.knowledge;

import com.example.ai.common.config.AppProperties;
import com.example.ai.common.util.SensitiveMasker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads bundled knowledge documents (classpath:knowledge/*.md) into the knowledge base on startup.
 * Documents carry a small front-matter header with metadata:
 * <pre>
 * ---
 * title: 退款政策
 * version: v2
 * effective_at: 2026-01-01
 * expires_at: 2027-12-31
 * doc_type: refund
 * ---
 * </pre>
 * Ingestion is idempotent by title, so restarts and existing databases are safe.
 */
@Slf4j
@Component
@Order(2)
@RequiredArgsConstructor
public class KnowledgeBootstrap implements ApplicationRunner {

    private final KnowledgeService knowledgeService;
    private final AppProperties properties;

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.getKnowledge().isBootstrap()) {
            log.info("Knowledge bootstrap disabled (app.knowledge.bootstrap=false)");
            return;
        }
        try {
            knowledgeService.ensureBase();
            Resource[] resources = new PathMatchingResourcePatternResolver().getResources("classpath*:knowledge/*.md");
            List<Resource> ordered = Arrays.stream(resources)
                    .filter(Resource::exists)
                    .sorted(Comparator.comparing(r -> String.valueOf(r.getFilename())))
                    .toList();
            int loaded = 0;
            int skipped = 0;
            for (Resource resource : ordered) {
                try {
                    String filename = resource.getFilename();
                    if (filename == null || filename.startsWith("_")) {
                        continue;
                    }
                    String raw = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                    ParsedSeed seed = parseFrontMatter(raw, filename);
                    if (knowledgeService.ingestSeed(seed.title, filename, seed.body, seed.version, seed.effectiveAt,
                            seed.expiresAt, seed.docType) != null) {
                        loaded++;
                    } else {
                        skipped++;
                    }
                } catch (Exception e) {
                    log.warn("Failed to bootstrap knowledge document {}: {}", resource.getFilename(),
                            SensitiveMasker.maskAndTruncate(e.getMessage(), 300));
                }
            }
            int restoredVectors = knowledgeService.restorePublishedVectors();
            log.info("Knowledge bootstrap finished: candidates={}, loaded={}, skipped={}, restoredVectors={}",
                    ordered.size(), loaded, skipped, restoredVectors);
        } catch (Exception e) {
            log.warn("Knowledge bootstrap skipped: {}", SensitiveMasker.maskAndTruncate(e.getMessage(), 300));
        }
    }

    private record ParsedSeed(String title, String version, LocalDate effectiveAt, LocalDate expiresAt,
                              String docType, String body) {
    }

    private static final Set<String> META_KEYS = Set.of("title", "version", "effective_at", "expires_at", "doc_type");

    static ParsedSeed parseFrontMatter(String raw, String filename) {
        String text = raw.replace("\r\n", "\n").replace('\r', '\n');
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        Map<String, String> meta = new HashMap<>();
        String body = text;
        if (text.startsWith("---\n")) {
            int end = text.indexOf("\n---", 4);
            if (end > 0) {
                String header = text.substring(4, end);
                for (String line : header.split("\n")) {
                    int colon = line.indexOf(':');
                    if (colon <= 0) {
                        continue;
                    }
                    String key = line.substring(0, colon).trim().toLowerCase();
                    String value = line.substring(colon + 1).trim();
                    if (META_KEYS.contains(key) && !value.isEmpty()) {
                        meta.put(key, value);
                    }
                }
                body = text.substring(end + 4);
                if (body.startsWith("\n")) {
                    body = body.substring(1);
                }
            }
        }
        String title = meta.getOrDefault("title", filename.replaceFirst("\\.md$", ""));
        String version = meta.get("version");
        LocalDate effectiveAt = parseDate(meta.get("effective_at"));
        LocalDate expiresAt = parseDate(meta.get("expires_at"));
        String docType = meta.get("doc_type");
        return new ParsedSeed(title, version, effectiveAt, expiresAt, docType, body.trim());
    }

    private static LocalDate parseDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (Exception e) {
            return null;
        }
    }
}
