package com.daff.localrag.chunking;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ChunkingServiceTest {

    private ChunkingService service;

    @BeforeEach
    void setUp() {
        service = new ChunkingService();
    }

    // -----------------------------------------------------------------------
    // Empty / blank content
    // -----------------------------------------------------------------------

    @Test
    void emptyContent_returnsNoChunks() {
        List<TextChunk> result = service.chunk("file.txt", "", ChunkingOptions.defaults());
        assertThat(result).isEmpty();
    }

    @Test
    void blankContent_returnsNoChunks() {
        List<TextChunk> result = service.chunk("file.txt", "   \n  \n", ChunkingOptions.defaults());
        assertThat(result).isEmpty();
    }

    @Test
    void nullContent_returnsNoChunks() {
        List<TextChunk> result = service.chunk("file.txt", null, ChunkingOptions.defaults());
        assertThat(result).isEmpty();
    }

    // -----------------------------------------------------------------------
    // Small content — single chunk
    // -----------------------------------------------------------------------

    @Test
    void smallContent_returnsOneChunk() {
        String content = "line one\nline two\nline three";
        List<TextChunk> result = service.chunk("small.txt", content, ChunkingOptions.defaults());

        assertThat(result).hasSize(1);
        TextChunk chunk = result.get(0);
        assertThat(chunk.sourcePath()).isEqualTo("small.txt");
        assertThat(chunk.chunkIndex()).isZero();
        assertThat(chunk.content()).isEqualTo(content);
        assertThat(chunk.charCount()).isEqualTo(content.length());
    }

    // -----------------------------------------------------------------------
    // Line numbers are preserved
    // -----------------------------------------------------------------------

    @Test
    void lineNumbers_arePreserved() {
        // 5 lines, small options so each chunk fits them all
        String content = "a\nb\nc\nd\ne";
        List<TextChunk> result = service.chunk("nums.txt", content, new ChunkingOptions(1000, 0));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).startLine()).isEqualTo(1);
        assertThat(result.get(0).endLine()).isEqualTo(5);
    }

    @Test
    void lineNumbers_secondChunkStartsAfterFirst_whenNoOverlap() {
        // Build ~10 lines of 100 chars each => ~1000 chars total
        // maxCharsPerChunk = 350 → roughly 3 lines per chunk, no overlap
        String line   = "x".repeat(99); // 99 + '\n' = 100 chars
        String content = IntStream.rangeClosed(1, 10)
                .mapToObj(i -> line)
                .collect(Collectors.joining("\n"));

        List<TextChunk> result = service.chunk("big.txt", content, new ChunkingOptions(350, 0));

        assertThat(result.size()).isGreaterThan(1);

        // First chunk starts at line 1
        assertThat(result.get(0).startLine()).isEqualTo(1);

        // Each subsequent chunk starts right after the previous one ends
        for (int i = 1; i < result.size(); i++) {
            int expectedStart = result.get(i - 1).endLine() + 1;
            assertThat(result.get(i).startLine())
                    .as("chunk[%d].startLine", i)
                    .isEqualTo(expectedStart);
        }
    }

    // -----------------------------------------------------------------------
    // Large content — multiple chunks
    // -----------------------------------------------------------------------

    @Test
    void largeContent_returnsMultipleChunks() {
        // 20 lines of 200 chars = ~4000 chars; maxCharsPerChunk = 1000 → at least 4 chunks
        String line    = "y".repeat(199);
        String content = IntStream.rangeClosed(1, 20)
                .mapToObj(i -> line)
                .collect(Collectors.joining("\n"));

        List<TextChunk> result = service.chunk("large.txt", content, new ChunkingOptions(1000, 0));

        assertThat(result.size()).isGreaterThanOrEqualTo(4);
        result.forEach(c -> assertThat(c.charCount()).isLessThanOrEqualTo(1000 + 199 + 1));
    }

    // -----------------------------------------------------------------------
    // Overlap
    // -----------------------------------------------------------------------

    @Test
    void overlap_isAppliedBetweenChunks() {
        // 6 lines of exactly 100 chars each (99 'a' + implicit newline)
        String line   = "a".repeat(99);
        String content = IntStream.rangeClosed(1, 6)
                .mapToObj(i -> line)
                .collect(Collectors.joining("\n"));

        // maxCharsPerChunk = 300 (fits ~3 lines), overlap = 100 (fits ~1 line)
        ChunkingOptions opts = new ChunkingOptions(300, 100);
        List<TextChunk> result = service.chunk("overlap.txt", content, opts);

        assertThat(result.size()).isGreaterThan(1);

        // The second chunk must start before the first chunk's endLine (overlap)
        int firstEnd   = result.get(0).endLine();
        int secondStart = result.get(1).startLine();
        assertThat(secondStart).isLessThan(firstEnd + 1);
    }

    @Test
    void chunkIndex_isSequential() {
        String line    = "z".repeat(99);
        String content = IntStream.rangeClosed(1, 12)
                .mapToObj(i -> line)
                .collect(Collectors.joining("\n"));

        List<TextChunk> result = service.chunk("idx.txt", content, new ChunkingOptions(300, 0));

        for (int i = 0; i < result.size(); i++) {
            assertThat(result.get(i).chunkIndex()).isEqualTo(i);
        }
    }
}
