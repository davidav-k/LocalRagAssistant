package com.daff.localrag.contextpack;

import com.daff.localrag.retrieval.RetrievalMode;

import java.util.List;

public record ContextPackResult(
        String query,
        int limit,
        RetrievalMode mode,
        int chunksCount,
        int includedChunkCount,
        int estimatedTokenCount,
        boolean truncated,
        String markdown,
        List<ContextPackChunk> chunks
) {
    public ContextPackResult(
            String query,
            int limit,
            RetrievalMode mode,
            int chunksCount,
            String markdown,
            List<ContextPackChunk> chunks
    ) {
        this(query, limit, mode, chunksCount, chunksCount, estimateTokens(markdown), false, markdown, chunks);
    }

    private static int estimateTokens(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return Math.max(1, (int) Math.ceil(text.length() / 4.0));
    }
}
