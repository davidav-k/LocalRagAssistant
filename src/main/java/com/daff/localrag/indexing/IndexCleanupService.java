package com.daff.localrag.indexing;

import com.daff.localrag.scanner.ScanProfile;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class IndexCleanupService {

    private final DocumentRepository documentRepository;
    private final ChunkRepository chunkRepository;
    private final TransactionTemplate transactionTemplate;

    public int cleanupStaleDocuments(String repositoryRoot, String profile, Instant lastSeenBefore) {
        validateScope(repositoryRoot, profile);
        if (lastSeenBefore == null) {
            throw new IllegalArgumentException("lastSeenBefore must not be null");
        }

        Instant cleanupStartedAt = Instant.now();
        Integer deletedDocuments = transactionTemplate.execute(status -> documentRepository.deleteByRepositoryRootAndProfileAndLastSeenAtBefore(
                repositoryRoot,
                profile,
                lastSeenBefore
        ));
        int deletedCount = deletedDocuments == null ? 0 : deletedDocuments;
        long durationMs = Duration.between(cleanupStartedAt, Instant.now()).toMillis();

        if (deletedCount > 0) {
            log.info(
                    "[IndexCleanup] Removed stale document(s) repo={} profile={} staleBefore={} deletedDocuments={} durationMs={}",
                    repositoryRoot,
                    profile,
                    lastSeenBefore,
                    deletedCount,
                    durationMs
            );
        } else {
            log.debug(
                    "[IndexCleanup] Stale document cleanup completed repo={} profile={} staleBefore={} deletedDocuments=0 durationMs={}",
                    repositoryRoot,
                    profile,
                    lastSeenBefore,
                    durationMs
            );
        }

        return deletedCount;
    }

    public int cleanupOrphanChunks() {
        Instant cleanupStartedAt = Instant.now();
        long orphanChunksBefore = chunkRepository.countOrphanChunks();
        Integer deletedChunks = transactionTemplate.execute(status -> chunkRepository.deleteOrphanChunks());
        int deletedCount = deletedChunks == null ? 0 : deletedChunks;
        long durationMs = Duration.between(cleanupStartedAt, Instant.now()).toMillis();

        if (deletedCount > 0) {
            log.warn(
                    "[IndexCleanup] Removed orphan chunk(s) orphanChunksBefore={} deletedChunks={} durationMs={}",
                    orphanChunksBefore,
                    deletedCount,
                    durationMs
            );
        } else {
            log.debug(
                    "[IndexCleanup] Orphan chunk cleanup completed orphanChunksBefore={} deletedChunks=0 durationMs={}",
                    orphanChunksBefore,
                    durationMs
            );
        }

        return deletedCount;
    }

    public RepositoryConsistencyReport verifyRepositoryConsistency(String repositoryRoot, String profile) {
        return verifyRepositoryConsistency(repositoryRoot, profile, null, null);
    }

    public RepositoryConsistencyReport verifyRepositoryConsistency(
            String repositoryRoot,
            String profile,
            Collection<String> expectedDocumentPaths,
            Instant staleBefore
    ) {
        validateScope(repositoryRoot, profile);
        Instant verificationStartedAt = Instant.now();

        RepositoryConsistencyReport report = transactionTemplate.execute(status -> new RepositoryConsistencyReport(
                repositoryRoot,
                profile,
                documentRepository.countByRepositoryRootAndProfile(repositoryRoot, profile),
                chunkRepository.countByRepositoryRootAndProfile(repositoryRoot, profile),
                0,
                documentRepository.countDuplicatePathGroups(repositoryRoot, profile),
                documentRepository.countEmptyDocumentsByRepositoryRootAndProfile(repositoryRoot, profile),
                staleBefore == null
                        ? 0
                        : documentRepository.countByRepositoryRootAndProfileAndLastSeenAtBefore(
                                repositoryRoot,
                                profile,
                                staleBefore
                        ),
                missingScannedPathCount(repositoryRoot, profile, expectedDocumentPaths),
                unexpectedDocumentPathCount(repositoryRoot, profile, expectedDocumentPaths),
                documentRepository.countInvalidScopeDocuments(repositoryRoot, ScanProfile.supportedValues()),
                documentRepository.countMissingMetadataDocuments(repositoryRoot, profile),
                documentRepository.countInvalidHashDocuments(repositoryRoot, profile),
                documentRepository.countInconsistentIndexedTimestampDocuments(repositoryRoot, profile)
        ));
        RepositoryConsistencyReport consistencyReport = report == null
                ? new RepositoryConsistencyReport(repositoryRoot, profile, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
                : report;
        long durationMs = Duration.between(verificationStartedAt, Instant.now()).toMillis();

        if (consistencyReport.consistent()) {
            log.debug(
                    "[IndexCleanup] Repository consistency verified repo={} profile={} documents={} chunks={} issueCount=0 durationMs={}",
                    consistencyReport.repositoryRoot(),
                    consistencyReport.profile(),
                    consistencyReport.documentCount(),
                    consistencyReport.chunkCount(),
                    durationMs
            );
        } else {
            log.warn(
                    "[IndexCleanup] Repository consistency issues repo={} profile={} documents={} chunks={} orphanChunks={} duplicatePathGroups={} emptyDocuments={} staleDocuments={} missingScannedPaths={} unexpectedDocumentPaths={} invalidScopeDocuments={} missingMetadataDocuments={} invalidHashDocuments={} inconsistentIndexedTimestampDocuments={} issueCount={} durationMs={}",
                    consistencyReport.repositoryRoot(),
                    consistencyReport.profile(),
                    consistencyReport.documentCount(),
                    consistencyReport.chunkCount(),
                    consistencyReport.orphanChunkCount(),
                    consistencyReport.duplicatePathGroupCount(),
                    consistencyReport.emptyDocumentCount(),
                    consistencyReport.staleDocumentCount(),
                    consistencyReport.missingScannedPathCount(),
                    consistencyReport.unexpectedDocumentPathCount(),
                    consistencyReport.invalidScopeDocumentCount(),
                    consistencyReport.missingMetadataDocumentCount(),
                    consistencyReport.invalidHashDocumentCount(),
                    consistencyReport.inconsistentIndexedTimestampDocumentCount(),
                    consistencyReport.issueCount(),
                    durationMs
            );
        }

        return consistencyReport;
    }

    private long missingScannedPathCount(
            String repositoryRoot,
            String profile,
            Collection<String> expectedDocumentPaths
    ) {
        if (expectedDocumentPaths == null) {
            return 0;
        }
        Set<String> actualPaths = new HashSet<>(documentRepository.findPathsByRepositoryRootAndProfileOrderByPath(
                repositoryRoot,
                profile
        ));
        return expectedDocumentPaths.stream()
                .filter(path -> !actualPaths.contains(path))
                .count();
    }

    private long unexpectedDocumentPathCount(
            String repositoryRoot,
            String profile,
            Collection<String> expectedDocumentPaths
    ) {
        if (expectedDocumentPaths == null) {
            return 0;
        }
        Set<String> expectedPaths = new HashSet<>(expectedDocumentPaths);
        List<String> actualPaths = documentRepository.findPathsByRepositoryRootAndProfileOrderByPath(
                repositoryRoot,
                profile
        );
        return actualPaths.stream()
                .filter(path -> !expectedPaths.contains(path))
                .count();
    }

    public IndexCleanupConsistency checkConsistency(
            String repositoryRoot,
            String profile,
            Instant staleBefore
    ) {
        validateScope(repositoryRoot, profile);
        if (staleBefore == null) {
            throw new IllegalArgumentException("staleBefore must not be null");
        }

        return transactionTemplate.execute(status -> new IndexCleanupConsistency(
                repositoryRoot,
                profile,
                documentRepository.countByRepositoryRootAndProfile(repositoryRoot, profile),
                chunkRepository.countByRepositoryRootAndProfile(repositoryRoot, profile),
                documentRepository.countEmptyDocumentsByRepositoryRootAndProfile(repositoryRoot, profile),
                documentRepository.countByRepositoryRootAndProfileAndLastSeenAtBefore(repositoryRoot, profile, staleBefore)
        ));
    }

    public IndexCleanupConsistency summarizeCounts(String repositoryRoot, String profile) {
        validateScope(repositoryRoot, profile);

        return transactionTemplate.execute(status -> new IndexCleanupConsistency(
                repositoryRoot,
                profile,
                documentRepository.countByRepositoryRootAndProfile(repositoryRoot, profile),
                chunkRepository.countByRepositoryRootAndProfile(repositoryRoot, profile),
                0,
                0
        ));
    }

    public void logConsistency(IndexCleanupConsistency consistency) {
        log.info(
                "[IndexCleanup] Consistency repo={} profile={} documents={} chunks={} emptyDocuments={} staleDocuments={}",
                consistency.repositoryRoot(),
                consistency.profile(),
                consistency.documentCount(),
                consistency.chunkCount(),
                consistency.emptyDocumentCount(),
                consistency.staleDocumentCount()
        );
    }

    private void validateScope(String repositoryRoot, String profile) {
        if (repositoryRoot == null || repositoryRoot.isBlank()) {
            throw new IllegalArgumentException("repositoryRoot must not be blank");
        }

        if (profile == null || profile.isBlank()) {
            throw new IllegalArgumentException("profile must not be blank");
        }
    }
}
