package com.daff.localrag.web.response;

public record ContextPackChunkResponse(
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
