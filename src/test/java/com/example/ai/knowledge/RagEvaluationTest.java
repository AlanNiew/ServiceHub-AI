package com.example.ai.knowledge;

import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.rag.RagResponse;
import com.example.ai.rag.RagService;
import com.example.ai.common.config.AppProperties;
import com.example.ai.chat.llm.local.LocalEmbeddingModel;
import com.example.ai.vectorstore.InMemoryVectorStore;
import com.example.ai.vectorstore.VectorHit;
import com.example.ai.vectorstore.KnowledgeVectorStore;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class RagEvaluationTest {

    private static final Pattern TITLE = Pattern.compile("(?m)^title:\\s*(.+)$");

    @Autowired
    private KnowledgeSearchService searchService;

    @Autowired
    private AppProperties properties;

    @Autowired
    private KnowledgeVectorStore vectorStore;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RagService ragService;

    record EvalCase(String id, String question, String expectedTitle, String referenceAnswer,
                    List<String> expectedTerms) {
    }

    @Test
    void evaluatesThirtyGroundedQuestionsAcrossRetrievalSettings() throws Exception {
        List<EvalCase> cases;
        try (var input = new ClassPathResource("rag-evaluation.json").getInputStream()) {
            cases = objectMapper.readValue(input, new TypeReference<>() {
            });
        }
        assertEquals(30, cases.size(), "the core RAG evaluation set must contain 30 cases");
        assertTrue(vectorStore.count() > 0, "published knowledge chunks must be restored into the active vector index");
        assertEquals(30, cases.stream().map(EvalCase::id).collect(java.util.stream.Collectors.toSet()).size(),
                "evaluation IDs must be unique");
        for (EvalCase testCase : cases) {
            assertFalse(testCase.question().isBlank());
            assertFalse(testCase.referenceAnswer().isBlank());
            assertFalse(testCase.expectedTerms().isEmpty());
        }

        double originalThreshold = properties.getVector().getScoreThreshold();
        Metrics top3;
        Metrics top5;
        Metrics top10;
        Metrics lowThreshold;
        Metrics highThreshold;
        Metrics chunks300;
        Metrics chunks500;
        Metrics chunks800;
        AnswerMetrics answerMetrics;
        try {
            top3 = evaluate(cases, 3);
            top5 = evaluate(cases, 5);
            top10 = evaluate(cases, 10);
            chunks300 = evaluateChunking(cases, 300, 50);
            chunks500 = evaluateChunking(cases, 500, 80);
            chunks800 = evaluateChunking(cases, 800, 120);
            properties.getVector().setScoreThreshold(0.10);
            lowThreshold = evaluate(cases, 5);
            properties.getVector().setScoreThreshold(0.25);
            highThreshold = evaluate(cases, 5);
            properties.getVector().setScoreThreshold(originalThreshold);
            answerMetrics = evaluateAnswers(cases);
        } finally {
            properties.getVector().setScoreThreshold(originalThreshold);
        }

        String report = "# RAG Retrieval Evaluation\n\n"
                + "Cases: " + cases.size() + "\n\n"
                + "Local embedded knowledge set; retrieval recall means the expected source title appears in top-k.\n\n"
                + "| Setting | Recall | Precision | MRR | Expected term coverage |\n|---|---:|---:|---:|---:|\n"
                + row("Top-K 3, threshold " + originalThreshold, top3)
                + row("Top-K 5, threshold " + originalThreshold, top5)
                + row("Top-K 10, threshold " + originalThreshold, top10)
                + row("Top-K 5, threshold 0.10", lowThreshold)
                + row("Top-K 5, threshold 0.25", highThreshold)
                + row("Chunks 300/50, Top-K 5, threshold " + originalThreshold, chunks300)
                + row("Chunks 500/80, Top-K 5, threshold " + originalThreshold, chunks500)
                + row("Chunks 800/120, Top-K 5, threshold " + originalThreshold, chunks800)
                + "\n## Answer quality (local RAG generation)\n\n"
                + "| Answer success | Expected source citation accuracy | Expected key-term coverage |\n|---:|---:|---:|\n"
                + "| " + pct(answerMetrics.successRate()) + " | " + pct(answerMetrics.citationAccuracy())
                + " | " + pct(answerMetrics.termCoverage()) + " |\n"
                + "\nExpected source titles and reference answers are stored in `src/test/resources/rag-evaluation.json`.\n";
        Path reportPath = Path.of("target", "rag-evaluation-report.md");
        Files.createDirectories(reportPath.getParent());
        Files.writeString(reportPath, report);

        assertTrue(top5.hitRate() >= 0.60,
                "top-5 source recall must reach 60%; report: " + reportPath.toAbsolutePath());
        assertTrue(answerMetrics.successRate() >= 0.60,
                "local RAG answer success must reach 60%; report: " + reportPath.toAbsolutePath());
        assertTrue(answerMetrics.citationAccuracy() >= 0.60,
                "local RAG must cite the expected source for at least 60% of cases; report: " + reportPath.toAbsolutePath());
        assertTrue(answerMetrics.termCoverage() >= 0.50,
                "local RAG answer key-term coverage must reach 50%; report: " + reportPath.toAbsolutePath());
    }

    private AnswerMetrics evaluateAnswers(List<EvalCase> cases) {
        AuthPrincipal evaluator = new AuthPrincipal(1L, "rag-evaluator", "RAG Evaluator", "CUSTOMER");
        int success = 0;
        int citedExpectedSource = 0;
        int coveredTerms = 0;
        for (EvalCase testCase : cases) {
            RagResponse response = ragService.query(evaluator, testCase.question(), 5);
            if (response.matched() && !response.degraded() && !response.answer().isBlank()
                    && !RagService.NO_ANSWER.equals(response.answer())) {
                success++;
            }
            if (response.citations().stream().anyMatch(c -> testCase.expectedTitle().equals(c.title()))) {
                citedExpectedSource++;
            }
            if (testCase.expectedTerms().stream().anyMatch(response.answer()::contains)) {
                coveredTerms++;
            }
        }
        return new AnswerMetrics(success / (double) cases.size(), citedExpectedSource / (double) cases.size(),
                coveredTerms / (double) cases.size());
    }

    private Metrics evaluate(List<EvalCase> cases, int topK) {
        int hit = 0;
        int termCovered = 0;
        double precision = 0;
        double reciprocalRank = 0;
        for (EvalCase testCase : cases) {
            List<VectorHit> results = searchService.search(testCase.question(), topK);
            long relevant = results.stream()
                    .filter(item -> testCase.expectedTitle().equals(item.metaString("title"))).count();
            if (relevant > 0) {
                hit++;
                precision += relevant / (double) results.size();
                int rank = 1;
                for (VectorHit result : results) {
                    if (testCase.expectedTitle().equals(result.metaString("title"))) {
                        reciprocalRank += 1.0 / rank;
                        break;
                    }
                    rank++;
                }
            }
            boolean hasExpectedTerm = results.stream()
                    .filter(item -> testCase.expectedTitle().equals(item.metaString("title")))
                    .map(VectorHit::content)
                    .anyMatch(content -> testCase.expectedTerms().stream().anyMatch(content::contains));
            if (hasExpectedTerm) {
                termCovered++;
            }
        }
        return new Metrics(hit / (double) cases.size(), precision / cases.size(),
                reciprocalRank / cases.size(), termCovered / (double) cases.size());
    }

    private Metrics evaluateChunking(List<EvalCase> cases, int chunkSize, int overlap) throws Exception {
        InMemoryVectorStore candidateIndex = new InMemoryVectorStore();
        LocalEmbeddingModel embeddingModel = new LocalEmbeddingModel(properties.getEmbedding().getDimensions());
        TextChunker chunker = new TextChunker();
        Resource[] resources = new PathMatchingResourcePatternResolver().getResources("classpath*:knowledge/*.md");
        long documentId = 1;
        for (Resource resource : resources) {
            String raw;
            try (var input = resource.getInputStream()) {
                raw = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
            int bodyStart = raw.indexOf("\n---\n", 4);
            Matcher titleMatch = TITLE.matcher(raw);
            if (bodyStart < 0 || !titleMatch.find()) {
                continue;
            }
            String title = titleMatch.group(1).trim();
            String body = raw.substring(bodyStart + 5);
            int chunkIndex = 0;
            for (TextChunker.Chunk chunk : chunker.chunk(body, chunkSize, overlap)) {
                String chunkId = "eval_" + chunkSize + "_" + documentId + "_" + chunkIndex++;
                candidateIndex.upsert(chunkId, documentId, chunk.content(),
                        embeddingModel.embedText(chunk.section() + "\n" + chunk.content()),
                        Map.of("title", title, "section", chunk.section()));
            }
            documentId++;
        }

        int hit = 0;
        int termCovered = 0;
        double precision = 0;
        double reciprocalRank = 0;
        for (EvalCase testCase : cases) {
            List<VectorHit> results = candidateIndex.search(embeddingModel.embedText(testCase.question()), 5,
                    properties.getVector().getScoreThreshold());
            long relevant = results.stream()
                    .filter(item -> testCase.expectedTitle().equals(item.metaString("title"))).count();
            if (relevant > 0) {
                hit++;
                precision += relevant / (double) results.size();
                for (int i = 0; i < results.size(); i++) {
                    if (testCase.expectedTitle().equals(results.get(i).metaString("title"))) {
                        reciprocalRank += 1.0 / (i + 1);
                        break;
                    }
                }
            }
            if (results.stream()
                    .filter(item -> testCase.expectedTitle().equals(item.metaString("title")))
                    .map(VectorHit::content)
                    .anyMatch(content -> testCase.expectedTerms().stream().anyMatch(content::contains))) {
                termCovered++;
            }
        }
        return new Metrics(hit / (double) cases.size(), precision / cases.size(),
                reciprocalRank / cases.size(), termCovered / (double) cases.size());
    }

    private static String row(String setting, Metrics metrics) {
        return "| " + setting + " | " + String.format("%.1f%%", metrics.hitRate() * 100)
                + " | " + String.format("%.1f%%", metrics.precision() * 100)
                + " | " + String.format("%.3f", metrics.mrr())
                + " | " + String.format("%.1f%%", metrics.termCoverage() * 100) + " |\n";
    }

    private static String pct(double value) {
        return String.format("%.1f%%", value * 100);
    }

    private record Metrics(double hitRate, double precision, double mrr, double termCoverage) {
    }

    private record AnswerMetrics(double successRate, double citationAccuracy, double termCoverage) {
    }
}
