package com.daff.localrag.retrieval;

import java.util.List;

public record RetrievalResult(
        String query,
        int limit,
        RetrievalMode mode,
        int resultsCount,
        List<RetrievedChunk> chunks
) {
}
