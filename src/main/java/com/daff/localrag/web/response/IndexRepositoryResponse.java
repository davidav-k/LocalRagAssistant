package com.daff.localrag.web.response;

public record IndexRepositoryResponse(
        String repositoryRoot,
        String profile,
        int scannedFiles,
        int indexedFiles,
        int updatedFiles,
        int unchangedFiles,
        int deletedFiles,
        int skippedFiles,
        long totalChunks,
        long totalEmbeddings,
        long batchCount,
        long cleanupDurationMs,
        long durationMs
) {
}
