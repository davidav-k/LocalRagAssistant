package com.daff.localrag.chunking;

public record ChunkingOptions(int maxCharsPerChunk, int overlapChars) {

    public static final int DEFAULT_MAX_CHARS = 3000;
    public static final int DEFAULT_OVERLAP    = 300;

    public static ChunkingOptions defaults() {
        return new ChunkingOptions(DEFAULT_MAX_CHARS, DEFAULT_OVERLAP);
    }
}
