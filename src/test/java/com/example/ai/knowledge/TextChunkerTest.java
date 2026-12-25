package com.example.ai.knowledge;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextChunkerTest {

    private final TextChunker chunker = new TextChunker();

    @Test
    void keepsMarkdownHeadingAsChunkSection() {
        var chunks = chunker.chunk("# 退款政策\n\n支持七天内申请退款。", 500, 80);

        assertEquals(1, chunks.size());
        assertEquals("退款政策", chunks.get(0).section());
        assertTrue(chunks.get(0).content().contains("支持七天内申请退款"));
    }

    @Test
    void returnsNoChunksForBlankText() {
        assertTrue(chunker.chunk(" \n  ", 500, 80).isEmpty());
    }
}
