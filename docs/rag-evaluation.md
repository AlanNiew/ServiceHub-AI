# RAG Retrieval Evaluation

The reproducible set is `src/test/resources/rag-evaluation.json` (30 customer questions, expected document titles, reference answers, and key terms). Run it with:

```bash
mvn -Dtest=RagEvaluationTest test
```

The test evaluates the bundled 15-document knowledge base with the local embedding model and in-memory vector store. It writes a fresh detailed report to `target/rag-evaluation-report.md`.

## Metrics

- **Recall**: share of questions where the expected source title appears in the top-K results.
- **Precision**: per-question share of returned chunks from the expected source, averaged over all questions.
- **MRR**: average reciprocal rank of the first chunk from the expected source.
- **Expected term coverage**: share of questions where at least one reference term appears in a returned chunk from the expected source.

## Baseline and parameter comparison

| Setting | Recall | Precision | MRR | Term coverage |
|---|---:|---:|---:|---:|
| Top-K 3, threshold 0.16 | 86.7% | 48.9% | 0.761 | 73.3% |
| Top-K 5, threshold 0.16 (current default) | 86.7% | 43.9% | 0.761 | 76.7% |
| Top-K 10, threshold 0.16 | 86.7% | 40.4% | 0.761 | 76.7% |
| Top-K 5, threshold 0.10 | 100.0% | 39.8% | 0.856 | 90.0% |
| Top-K 5, threshold 0.25 | 56.7% | 44.3% | 0.517 | 53.3% |
| Chunks 300/50, Top-K 5, threshold 0.16 | 86.7% | 44.4% | 0.778 | 76.7% |
| Chunks 500/80, Top-K 5, threshold 0.16 | 86.7% | 44.4% | 0.778 | 76.7% |
| Chunks 800/120, Top-K 5, threshold 0.16 | 86.7% | 44.4% | 0.778 | 76.7% |

## Answer quality (local RAG generation)

| Answer success | Expected source citation accuracy | Expected key-term coverage |
|---:|---:|---:|
| 86.7% | 86.7% | 80.0% |

Answer success requires a retrieved match, a non-degraded generation, and an answer other than the no-answer fallback. Citation accuracy checks whether the expected source title appears in the answer citations. Key-term coverage checks whether at least one expected term appears verbatim in each generated answer. This is a deterministic local-provider baseline, not a semantic judge for arbitrary hosted model output.

On this set, Top-K 10 adds no recall over Top-K 5 and lowers precision. Threshold 0.10 finds every expected source but returns a noisier result set. All three chunk size/overlap pairs produced the same aggregate metrics on this data. Keep the default threshold at 0.16 until a larger labeled set confirms the lower-threshold tradeoff.
