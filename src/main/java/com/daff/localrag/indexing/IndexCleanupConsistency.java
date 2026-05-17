package com.daff.localrag.indexing;

public record IndexCleanupConsistency(
        String repositoryRoot,
        String profile,
        long documentCount,
        long chunkCount,
        long emptyDocumentCount,
        long staleDocumentCount
) {
}
