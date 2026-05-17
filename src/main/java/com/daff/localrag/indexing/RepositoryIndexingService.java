package com.daff.localrag.indexing;

import com.daff.localrag.config.IndexingProperties;
import com.daff.localrag.config.RepositoryProperties;
import com.daff.localrag.scanner.RepositoryScanner;
import com.daff.localrag.scanner.ScanProfile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class RepositoryIndexingService {

    private final RepositoryScanner repositoryScanner;
    private final IndexingService indexingService;
    private final IndexCleanupService indexCleanupService;
    private final RepositoryProperties repositoryProperties;
    private final IndexingProperties indexingProperties;

    public RepositoryIndexingSummary indexRepository(Path repoPath, ScanProfile profile) throws IOException {
        Instant indexingStartedAt = Instant.now();
        Instant scanSeenAt = indexingStartedAt.truncatedTo(ChronoUnit.MILLIS);
        Path normalizedRepoPath = repoPath.toRealPath();
        String repositoryRoot = normalizedRepoPath.toString();
        String profileValue = profile.value();
        log.info("[INDEX] Scanning repository repo={} profile={}", repositoryRoot, profileValue);

        IndexingCounters counters = new IndexingCounters();
        repositoryScanner.scanAcceptedFiles(normalizedRepoPath, profile, file -> {
            String relativePath = toRepositoryRelativePath(normalizedRepoPath, file);

            try {
                long fileSizeBytes = Files.size(file);
                if (fileSizeBytes > repositoryProperties.getMaxFileSizeBytes()) {
                    counters.skippedFiles++;
                    log.warn(
                            "[Indexing] Skipping oversized repository file repo={} profile={} path={} sizeBytes={} maxFileSizeBytes={}",
                            repositoryRoot,
                            profileValue,
                            relativePath,
                            fileSizeBytes,
                            repositoryProperties.getMaxFileSizeBytes()
                    );
                    return;
                }
                log.debug("[Indexing] Processing repository file repo={} profile={} path={}",
                        repositoryRoot, profileValue, relativePath);
                String content = Files.readString(file, StandardCharsets.UTF_8);
                IndexingResult result = indexingService.index(
                        repositoryRoot,
                        profileValue,
                        relativePath,
                        content,
                        scanSeenAt
                );
                if (result.created()) {
                    counters.indexedFiles++;
                } else if (result.updated()) {
                    counters.updatedFiles++;
                } else if (result.unchanged()) {
                    counters.unchangedFiles++;
                } else if (result.skipped()) {
                    counters.skippedFiles++;
                }
                if (!result.skipped()) {
                    counters.totalChunksStored += result.chunksStored();
                }
                counters.totalEmbeddings += result.embeddingsStored();
                counters.batchCount += result.batchCount();
            } catch (NoSuchFileException exception) {
                counters.skippedFiles++;
                log.debug("[Indexing] Repository file disappeared before indexing repo={} profile={} path={}",
                        repositoryRoot, profileValue, relativePath);
            } catch (UncheckedIOException exception) {
                if (Files.exists(file)) {
                    indexingService.markSeen(repositoryRoot, profileValue, relativePath, scanSeenAt);
                }
                counters.skippedFiles++;
                log.debug("[Indexing] Skipping unreadable repository file repo={} profile={} path={} reason={}",
                        repositoryRoot, profileValue, relativePath, exception.getMessage());
            } catch (Exception exception) {
                if (Files.exists(file)) {
                    indexingService.markSeen(repositoryRoot, profileValue, relativePath, scanSeenAt);
                }
                counters.skippedFiles++;
                log.debug("[Indexing] Skipping unindexable repository file repo={} profile={} path={} reason={}",
                        repositoryRoot, profileValue, relativePath, exception.getMessage());
            } finally {
                counters.scannedFiles++;
                logProgress(repositoryRoot, profileValue, counters);
            }
        });

        Instant cleanupStartedAt = Instant.now();
        int deletedFiles = indexCleanupService.cleanupStaleDocuments(repositoryRoot, profileValue, scanSeenAt);
        int orphanChunksDeleted = indexCleanupService.cleanupOrphanChunks();
        log.info("[INDEX] Cleanup removed {} stale document(s) and {} orphan chunk(s)",
                deletedFiles,
                orphanChunksDeleted);
        long cleanupDurationMs = Duration.between(cleanupStartedAt, Instant.now()).toMillis();
        IndexCleanupConsistency consistency = cleanupConsistency(repositoryRoot, profileValue, scanSeenAt, deletedFiles);
        RepositoryConsistencyReport consistencyReport = indexCleanupService.verifyRepositoryConsistency(
                repositoryRoot,
                profileValue,
                null,
                scanSeenAt
        );
        if (!consistencyReport.consistent() && indexingProperties.isStrictConsistencyCheck()) {
            throw new IllegalStateException(
                    "Repository index consistency check failed: " + consistencyIssueSummary(consistencyReport)
            );
        }
        if (!consistencyReport.consistent()) {
            log.warn(
                    "[INDEX] Repository consistency issues after indexing; continuing because strict consistency check is disabled: {}",
                    consistencyIssueSummary(consistencyReport)
            );
        }
        long totalChunks = consistency.chunkCount();
        long durationMs = Duration.between(indexingStartedAt, Instant.now()).toMillis();
        double averageChunksPerFile = averageChunksPerFile(totalChunks, consistency.documentCount());
        double indexingRateFilesPerSecond = indexingRateFilesPerSecond(counters.scannedFiles, durationMs);

        RepositoryIndexingSummary summary = new RepositoryIndexingSummary(
                repositoryRoot,
                profileValue,
                counters.scannedFiles,
                counters.indexedFiles,
                counters.updatedFiles,
                counters.unchangedFiles,
                deletedFiles,
                counters.skippedFiles,
                totalChunks,
                counters.totalEmbeddings,
                counters.batchCount,
                durationMs,
                cleanupDurationMs,
                averageChunksPerFile,
                indexingRateFilesPerSecond
        );
        log.info(
                "[INDEX] Completed in {} ms repo={} profile={} scannedFiles={} indexedFiles={} updatedFiles={} unchangedFiles={} deletedFiles={} skippedFiles={} storedChunks={} totalChunks={} totalEmbeddings={} batchCount={} cleanupDurationMs={} averageChunksPerFile={} indexingRateFilesPerSecond={}",
                summary.durationMs(),
                summary.repositoryRoot(),
                summary.profile(),
                summary.scannedFiles(),
                summary.indexedFiles(),
                summary.updatedFiles(),
                summary.unchangedFiles(),
                summary.deletedFiles(),
                summary.skippedFiles(),
                counters.totalChunksStored,
                summary.totalChunks(),
                summary.totalEmbeddings(),
                summary.batchCount(),
                summary.cleanupDurationMs(),
                summary.averageChunksPerFile(),
                summary.indexingRateFilesPerSecond()
        );
        if (deletedFiles > 0 || orphanChunksDeleted > 0) {
            log.info(
                    "[Indexing] Repository sync cleanup repo={} profile={} deletedFiles={} orphanChunksDeleted={}",
                    repositoryRoot,
                    profileValue,
                    deletedFiles,
                    orphanChunksDeleted
            );
        }
        return summary;
    }

    private void logProgress(String repositoryRoot, String profile, IndexingCounters counters) {
        if (counters.scannedFiles > 0 && counters.scannedFiles % indexingProperties.getProgressLogInterval() == 0) {
            log.info(
                    "[INDEX] Processed file {} repo={} profile={} indexedFiles={} updatedFiles={} unchangedFiles={} skippedFiles={} storedChunks={} batchCount={} totalEmbeddings={}",
                    counters.scannedFiles,
                    repositoryRoot,
                    profile,
                    counters.indexedFiles,
                    counters.updatedFiles,
                    counters.unchangedFiles,
                    counters.skippedFiles,
                    counters.totalChunksStored,
                    counters.batchCount,
                    counters.totalEmbeddings
            );
        }
    }

    private String consistencyIssueSummary(RepositoryConsistencyReport report) {
        return "repo=%s profile=%s issueCount=%d orphanChunks=%d duplicatePathGroups=%d emptyDocuments=%d staleDocuments=%d missingScannedPaths=%d unexpectedDocumentPaths=%d invalidScopeDocuments=%d missingMetadataDocuments=%d invalidHashDocuments=%d inconsistentIndexedTimestampDocuments=%d"
                .formatted(
                        report.repositoryRoot(),
                        report.profile(),
                        report.issueCount(),
                        report.orphanChunkCount(),
                        report.duplicatePathGroupCount(),
                        report.emptyDocumentCount(),
                        report.staleDocumentCount(),
                        report.missingScannedPathCount(),
                        report.unexpectedDocumentPathCount(),
                        report.invalidScopeDocumentCount(),
                        report.missingMetadataDocumentCount(),
                        report.invalidHashDocumentCount(),
                        report.inconsistentIndexedTimestampDocumentCount()
                );
    }

    private double averageChunksPerFile(long totalChunks, long documentCount) {
        if (documentCount == 0) {
            return 0.0;
        }

        return (double) totalChunks / documentCount;
    }

    private IndexCleanupConsistency cleanupConsistency(
            String repositoryRoot,
            String profile,
            Instant indexingStartedAt,
            int deletedFiles
    ) {
        if (deletedFiles > 0 || log.isDebugEnabled()) {
            IndexCleanupConsistency consistency = indexCleanupService.checkConsistency(
                    repositoryRoot,
                    profile,
                    indexingStartedAt
            );
            if (deletedFiles > 0) {
                indexCleanupService.logConsistency(consistency);
            } else {
                log.debug(
                        "[IndexCleanup] Consistency repo={} profile={} documents={} chunks={} emptyDocuments={} staleDocuments={}",
                        consistency.repositoryRoot(),
                        consistency.profile(),
                        consistency.documentCount(),
                        consistency.chunkCount(),
                        consistency.emptyDocumentCount(),
                        consistency.staleDocumentCount()
                );
            }
            return consistency;
        }

        return indexCleanupService.summarizeCounts(repositoryRoot, profile);
    }

    private double indexingRateFilesPerSecond(int scannedFiles, long durationMs) {
        if (scannedFiles == 0) {
            return 0.0;
        }

        return scannedFiles * 1000.0 / Math.max(durationMs, 1);
    }

    private String toRepositoryRelativePath(Path repoPath, Path file) {
        return repoPath.relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
    }

    private static class IndexingCounters {
        private int scannedFiles;
        private int indexedFiles;
        private int updatedFiles;
        private int unchangedFiles;
        private int skippedFiles;
        private long totalChunksStored;
        private long totalEmbeddings;
        private long batchCount;
    }
}
