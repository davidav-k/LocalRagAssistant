package com.daff.localrag.web.response;

import java.util.List;

public record RetrievalResponse(
        String query,
        int limit,
        String mode,
        String repositoryRoot,
        String profile,
        int resultsCount,
        List<RetrievedChunkResponse> chunks
) {
}
