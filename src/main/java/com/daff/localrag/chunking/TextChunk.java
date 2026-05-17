package com.daff.localrag.chunking;

public record TextChunk(
        String sourcePath,
        int chunkIndex,
        String content,
        int startLine,
        int endLine,
        int charCount
) {
}
