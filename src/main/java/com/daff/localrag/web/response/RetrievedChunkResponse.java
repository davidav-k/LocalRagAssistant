package com.daff.localrag.web.response;

public record RetrievedChunkResponse(
        String repositoryRoot,
        String profile,
        String path,
        int chunkIndex,
        String content,
        int startLine,
        int endLine,
        int charCount,
        double score,
        Double keywordScore,
        Double semanticScore
) {
}
