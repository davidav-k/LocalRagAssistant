package com.daff.localrag.retrieval;

public record RetrievedChunk(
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

    public RetrievedChunk(
            String path,
            int chunkIndex,
            String content,
            int startLine,
            int endLine,
            int charCount,
            double score
    ) {
        this("manual", "all", path, chunkIndex, content, startLine, endLine, charCount, score, null, null);
    }

    public RetrievedChunk(
            String repositoryRoot,
            String profile,
            String path,
            int chunkIndex,
            String content,
            int startLine,
            int endLine,
            int charCount,
            double score
    ) {
        this(repositoryRoot, profile, path, chunkIndex, content, startLine, endLine, charCount, score, null, null);
    }

    double keywordScoreValue() {
        return keywordScore == null ? 0.0 : keywordScore;
    }

    double semanticScoreValue() {
        return semanticScore == null ? 0.0 : semanticScore;
    }
}
