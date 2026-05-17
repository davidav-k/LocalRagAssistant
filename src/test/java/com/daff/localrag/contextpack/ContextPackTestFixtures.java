package com.daff.localrag.contextpack;

import com.daff.localrag.retrieval.RetrievalMode;
import com.daff.localrag.retrieval.RetrievalResult;
import com.daff.localrag.retrieval.RetrievedChunk;

import java.util.List;

final class ContextPackTestFixtures {

    private static final String DEFAULT_REPOSITORY_ROOT = "/repos/localrag";
    private static final String DEFAULT_PROFILE = "all";

    private ContextPackTestFixtures() {
    }

    static RetrievalResult retrievalResult(String query, int limit, RetrievalMode mode, List<RetrievedChunk> chunks) {
        return new RetrievalResult(query, limit, mode, chunks.size(), chunks);
    }

    static RetrievedChunk chunk(String path, int chunkIndex, double score, String content, int startLine, int endLine) {
        return chunk(DEFAULT_REPOSITORY_ROOT, DEFAULT_PROFILE, path, chunkIndex, score, content, startLine, endLine);
    }

    static RetrievedChunk chunk(
            String repositoryRoot,
            String profile,
            String path,
            int chunkIndex,
            double score,
            String content,
            int startLine,
            int endLine
    ) {
        return new RetrievedChunk(
                repositoryRoot,
                profile,
                path,
                chunkIndex,
                content,
                startLine,
                endLine,
                content == null ? 0 : content.length(),
                score
        );
    }
}
