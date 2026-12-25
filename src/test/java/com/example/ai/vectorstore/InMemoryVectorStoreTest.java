package com.example.ai.vectorstore;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InMemoryVectorStoreTest {

    @Test
    void batchUpsertStoresAllPointsAndHonorsDocumentScope() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.upsertBatch(List.of(
                new VectorPoint("a", 10L, "first", new float[]{1, 0}, Map.of("title", "first")),
                new VectorPoint("b", 20L, "second", new float[]{1, 0}, Map.of("title", "second"))));

        assertEquals(2, store.count());
        List<VectorHit> scoped = store.search(new float[]{1, 0}, 5, 0, List.of(20L));
        assertEquals(1, scoped.size());
        assertEquals(20L, scoped.get(0).documentId());
        assertEquals("second", scoped.get(0).content());
    }
}
