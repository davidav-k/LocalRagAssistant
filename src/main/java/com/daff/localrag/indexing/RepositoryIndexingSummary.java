package com.daff.localrag.indexing;

public record RepositoryIndexingSummary(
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
        long durationMs,
        long cleanupDurationMs,
        double averageChunksPerFile,
        double indexingRateFilesPerSecond
) {
}
