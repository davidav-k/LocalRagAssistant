package com.daff.localrag.indexing;

public record RepositoryConsistencyReport(
        String repositoryRoot,
        String profile,
        long documentCount,
        long chunkCount,
        long orphanChunkCount,
        long duplicatePathGroupCount,
        long emptyDocumentCount,
        long staleDocumentCount,
        long missingScannedPathCount,
        long unexpectedDocumentPathCount,
        long invalidScopeDocumentCount,
        long missingMetadataDocumentCount,
        long invalidHashDocumentCount,
        long inconsistentIndexedTimestampDocumentCount
) {

    public long issueCount() {
        return orphanChunkCount
                + duplicatePathGroupCount
                + emptyDocumentCount
                + staleDocumentCount
                + missingScannedPathCount
                + unexpectedDocumentPathCount
                + invalidScopeDocumentCount
                + missingMetadataDocumentCount
                + invalidHashDocumentCount
                + inconsistentIndexedTimestampDocumentCount;
    }

    public boolean consistent() {
        return issueCount() == 0;
    }
}
