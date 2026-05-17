package com.daff.localrag.contextpack;

public record ContextPackChunk(
        String repositoryRoot,
        String profile,
        String path,
        int chunkIndex,
        int startLine,
        int endLine,
        double score,
        String content
) {
}
