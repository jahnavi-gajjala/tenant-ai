package com.tenantbot.service;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ChunkerTest {
    private final Chunker chunker = new Chunker();

    @Test
    void returnsNoChunksForBlankInput() {
        assertTrue(chunker.split("  \n  ", 20, 3).isEmpty());
    }

    @Test
    void normalizesWhitespaceAndSplitsIntoBoundedChunks() {
        List<String> chunks = chunker.split("one two three four five six seven eight nine ten", 15, 3);
        assertTrue(chunks.size() > 1);
        assertTrue(chunks.stream().allMatch(chunk -> !chunk.isBlank() && chunk.length() <= 15));
        assertTrue(String.join(" ", chunks).contains("one"));
    }

    @Test
    void chunksNeverStartInTheMiddleOfAWord() {
        String text = "alpha bravo charlie delta echo foxtrot golf hotel india juliet kilo lima mike";
        java.util.Set<String> words = new java.util.HashSet<>(java.util.Arrays.asList(text.split(" ")));
        List<String> chunks = chunker.split(text, 22, 6);
        assertTrue(chunks.size() > 2);
        for (String chunk : chunks) {
            assertTrue(words.contains(chunk.split(" ")[0]), "chunk starts mid-word: " + chunk);
            assertTrue(chunk.length() <= 22);
        }
    }

    @Test
    void rejectsInvalidChunkConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> chunker.split("text", 0, 0));
        assertThrows(IllegalArgumentException.class, () -> chunker.split("text", 10, 10));
        assertThrows(IllegalArgumentException.class, () -> chunker.split("text", 10, -1));
    }
}
