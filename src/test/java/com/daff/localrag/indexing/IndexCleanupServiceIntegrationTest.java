package com.daff.localrag.indexing;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

@SpringBootTest
class IndexCleanupServiceIntegrationTest {

    @Autowired
    private IndexCleanupService indexCleanupService;

    @Autowired
    private IndexingService indexingService;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private ChunkRepository chunkRepository;

    @MockitoSpyBean
    private ChunkRepository spyChunkRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        chunkRepository.deleteAll();
        documentRepository.deleteAll();
        reset(spyChunkRepository);
    }

    @Test
    void orphanCleanupRemovesOnlyChunksWithoutDocuments() {
        indexingService.index("/repos/valid", "backend", "src/Valid.java", "class Valid {}\n");
        long validChunkCount = chunkRepository.count();
        UUID missingDocumentId = UUID.randomUUID();
        UUID orphanChunkId = UUID.randomUUID();

        jdbcTemplate.execute("set referential_integrity false");
        jdbcTemplate.update(
                """
                        insert into chunks (id, document_id, chunk_index, content, start_line, end_line, char_count, created_at)
                        values (?, ?, 0, 'orphan', 1, 1, 6, ?)
                        """,
                orphanChunkId,
                missingDocumentId,
                Timestamp.from(Instant.parse("2026-05-08T00:00:00Z"))
        );
        jdbcTemplate.execute("set referential_integrity true");

        assertThat(chunkRepository.count()).isEqualTo(validChunkCount + 1);

        int removedChunks = indexCleanupService.cleanupOrphanChunks();

        assertThat(removedChunks).isEqualTo(1);
        assertThat(chunkRepository.count()).isEqualTo(validChunkCount);
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from chunks where id = ?",
                Long.class,
                orphanChunkId
        )).isZero();
        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath(
                "/repos/valid",
                "backend",
                "src/Valid.java"
        )).isPresent();
    }

    @Test
    void orphanCleanupIsIdempotent() {
        UUID missingDocumentId = UUID.randomUUID();
        UUID orphanChunkId = UUID.randomUUID();

        jdbcTemplate.execute("set referential_integrity false");
        jdbcTemplate.update(
                """
                        insert into chunks (id, document_id, chunk_index, content, start_line, end_line, char_count, created_at)
                        values (?, ?, 0, 'orphan', 1, 1, 6, ?)
                        """,
                orphanChunkId,
                missingDocumentId,
                Timestamp.from(Instant.parse("2026-05-08T00:00:00Z"))
        );
        jdbcTemplate.execute("set referential_integrity true");

        assertThat(chunkRepository.countOrphanChunks()).isEqualTo(1);

        assertThat(indexCleanupService.cleanupOrphanChunks()).isEqualTo(1);
        assertThat(indexCleanupService.cleanupOrphanChunks()).isZero();
        assertThat(chunkRepository.countOrphanChunks()).isZero();
    }

    @Test
    void consistencyCheckReportsScopedDocumentChunkEmptyAndStaleCounts() {
        String repositoryRoot = "/repos/consistency";
        String otherRepositoryRoot = "/repos/other-consistency";
        Instant currentSeenAt = Instant.parse("2026-05-09T00:00:00Z");
        Instant staleBefore = Instant.parse("2026-05-08T00:00:00Z");

        indexingService.index(repositoryRoot, "backend", "src/Full.java", "class Full {}\n", currentSeenAt);
        indexingService.index(repositoryRoot, "backend", "src/Empty.java", "   ", currentSeenAt);
        indexingService.index(otherRepositoryRoot, "backend", "src/Other.java", "class Other {}\n", currentSeenAt);
        indexingService.index(repositoryRoot, "docs", "README.md", "# Docs\n", currentSeenAt);

        IndexCleanupConsistency consistency = indexCleanupService.checkConsistency(
                repositoryRoot,
                "backend",
                staleBefore
        );

        assertThat(consistency.repositoryRoot()).isEqualTo(repositoryRoot);
        assertThat(consistency.profile()).isEqualTo("backend");
        assertThat(consistency.documentCount()).isEqualTo(1);
        assertThat(consistency.chunkCount()).isEqualTo(1);
        assertThat(consistency.emptyDocumentCount()).isZero();
        assertThat(consistency.staleDocumentCount()).isZero();
    }

    @Test
    void repositoryConsistencyReportIncludesScopedCountsAndIssues() {
        String repositoryRoot = "/repos/report";
        insertDocument(
                "",
                "backend",
                "src/UnscopedCorruptRow.java",
                "120b3a6597dbb526195b51ab28ea69b6486258e8317fe2695fc8263b1d1b932f",
                Instant.parse("2026-05-08T00:00:00Z"),
                Instant.parse("2026-05-08T00:00:01Z"),
                Instant.parse("2026-05-08T00:00:02Z")
        );
        indexingService.index(repositoryRoot, "backend", "src/Valid.java", "class Valid {}\n");
        insertDocument(
                repositoryRoot,
                "backend",
                "src/InvalidHash.java",
                "short",
                Instant.parse("2026-05-08T00:00:00Z"),
                Instant.parse("2026-05-08T00:00:01Z"),
                Instant.parse("2026-05-08T00:00:02Z")
        );
        insertDocument(
                repositoryRoot,
                "backend",
                "src/InconsistentTimestamp.java",
                "120b3a6597dbb526195b51ab28ea69b6486258e8317fe2695fc8263b1d1b932f",
                Instant.parse("2026-05-08T00:00:02Z"),
                Instant.parse("2026-05-08T00:00:01Z"),
                Instant.parse("2026-05-08T00:00:03Z")
        );
        insertDocument(
                repositoryRoot,
                "",
                "src/InvalidProfile.java",
                "120b3a6597dbb526195b51ab28ea69b6486258e8317fe2695fc8263b1d1b932f",
                Instant.parse("2026-05-08T00:00:00Z"),
                Instant.parse("2026-05-08T00:00:01Z"),
                Instant.parse("2026-05-08T00:00:02Z")
        );
        insertOrphanChunk();

        RepositoryConsistencyReport report = indexCleanupService.verifyRepositoryConsistency(repositoryRoot, "backend");

        assertThat(report.repositoryRoot()).isEqualTo(repositoryRoot);
        assertThat(report.profile()).isEqualTo("backend");
        assertThat(report.documentCount()).isEqualTo(3);
        assertThat(report.chunkCount()).isEqualTo(1);
        assertThat(report.orphanChunkCount()).isZero();
        assertThat(report.emptyDocumentCount()).isEqualTo(2);
        assertThat(report.invalidScopeDocumentCount()).isEqualTo(1);
        assertThat(report.invalidHashDocumentCount()).isEqualTo(1);
        assertThat(report.inconsistentIndexedTimestampDocumentCount()).isEqualTo(1);
        assertThat(report.consistent()).isFalse();
        assertThat(report.issueCount()).isEqualTo(5);
    }

    @Test
    void repositoryConsistencyReportDoesNotTreatGlobalOrphanChunksAsScopedIssues() {
        String repositoryRoot = "/repos/orphan-scope";
        indexingService.index(repositoryRoot, "backend", "src/Valid.java", "class Valid {}\n");
        insertOrphanChunk();

        RepositoryConsistencyReport report = indexCleanupService.verifyRepositoryConsistency(repositoryRoot, "backend");

        assertThat(chunkRepository.countOrphanChunks()).isEqualTo(1);
        assertThat(report.orphanChunkCount()).isZero();
        assertThat(report.consistent()).isTrue();
    }

    @Test
    void consistencyReportDetectsDuplicatePathGroups() {
        String repositoryRoot = "/repos/duplicates";
        dropDocumentScopeUniqueConstraint();
        try {
            insertDocument(
                    repositoryRoot,
                    "backend",
                    "src/Duplicate.java",
                    "120b3a6597dbb526195b51ab28ea69b6486258e8317fe2695fc8263b1d1b932f",
                    Instant.parse("2026-05-08T00:00:00Z"),
                    Instant.parse("2026-05-08T00:00:01Z"),
                    Instant.parse("2026-05-08T00:00:02Z")
            );
            insertDocument(
                    repositoryRoot,
                    "backend",
                    "src/Duplicate.java",
                    "120b3a6597dbb526195b51ab28ea69b6486258e8317fe2695fc8263b1d1b932f",
                    Instant.parse("2026-05-08T00:00:00Z"),
                    Instant.parse("2026-05-08T00:00:01Z"),
                    Instant.parse("2026-05-08T00:00:02Z")
            );

            RepositoryConsistencyReport report = indexCleanupService.verifyRepositoryConsistency(repositoryRoot, "backend");

            assertThat(report.duplicatePathGroupCount()).isEqualTo(1);
            assertThat(report.consistent()).isFalse();
        } finally {
            jdbcTemplate.update("delete from chunks");
            jdbcTemplate.update("delete from documents where repository_root = ?", repositoryRoot);
            addDocumentScopeUniqueConstraint();
        }
    }

    @Test
    void consistencyReportDetectsMismatchWithScannedPaths() {
        String repositoryRoot = "/repos/scanner-mismatch";
        indexingService.index(repositoryRoot, "backend", "src/Indexed.java", "class Indexed {}\n");

        RepositoryConsistencyReport report = indexCleanupService.verifyRepositoryConsistency(
                repositoryRoot,
                "backend",
                java.util.List.of("src/Expected.java"),
                Instant.now()
        );

        assertThat(report.missingScannedPathCount()).isEqualTo(1);
        assertThat(report.unexpectedDocumentPathCount()).isEqualTo(1);
        assertThat(report.consistent()).isFalse();
    }

    @Test
    void staleDocumentCleanupIsIdempotentAndScopedByRepositoryAndProfile() {
        Instant staleSeenAt = Instant.parse("2026-05-08T00:00:00Z");
        Instant currentSeenAt = Instant.parse("2026-05-08T00:01:00Z");
        Instant staleBefore = Instant.parse("2026-05-08T00:00:30Z");

        indexingService.index("/repos/stale", "backend", "src/Stale.java", "class Stale {}\n", staleSeenAt);
        indexingService.index("/repos/stale", "docs", "README.md", "# Docs\n", staleSeenAt);
        indexingService.index("/repos/other", "backend", "src/Other.java", "class Other {}\n", staleSeenAt);
        indexingService.index("/repos/stale", "backend", "src/Current.java", "class Current {}\n", currentSeenAt);

        assertThat(indexCleanupService.cleanupStaleDocuments("/repos/stale", "backend", staleBefore)).isEqualTo(1);
        assertThat(indexCleanupService.cleanupStaleDocuments("/repos/stale", "backend", staleBefore)).isZero();

        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath(
                "/repos/stale",
                "backend",
                "src/Stale.java"
        )).isEmpty();
        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath(
                "/repos/stale",
                "backend",
                "src/Current.java"
        )).isPresent();
        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath(
                "/repos/stale",
                "docs",
                "README.md"
        )).isPresent();
        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath(
                "/repos/other",
                "backend",
                "src/Other.java"
        )).isPresent();
    }

    @Test
    void cleanupAfterPartialIndexingFailureLeavesPreviousDocumentConsistent() {
        String repositoryRoot = "/repos/partial-failure";
        String path = "src/PartialFailure.java";
        Instant staleBefore = Instant.parse("2026-05-08T00:01:00Z");
        indexingService.index(repositoryRoot, "backend", path, "class PartialFailure {}\n", staleBefore);
        DocumentEntity originalDocument = documentRepository
                .findByRepositoryRootAndProfileAndPath(repositoryRoot, "backend", path)
                .orElseThrow();
        String originalHash = originalDocument.getContentHash();
        long originalChunkCount = chunkRepository.countByDocument(originalDocument);

        doThrow(new RuntimeException("forced chunk save failure"))
                .when(spyChunkRepository)
                .saveAll(any());

        assertThatThrownBy(() -> indexingService.index(
                repositoryRoot,
                "backend",
                path,
                "class PartialFailure { void changed() {} }\n",
                Instant.parse("2026-05-08T00:02:00Z")
        ))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("forced chunk save failure");

        assertThat(indexCleanupService.cleanupStaleDocuments(
                repositoryRoot,
                "backend",
                staleBefore
        )).isZero();
        DocumentEntity afterFailure = documentRepository
                .findByRepositoryRootAndProfileAndPath(repositoryRoot, "backend", path)
                .orElseThrow();

        assertThat(afterFailure.getContentHash()).isEqualTo(originalHash);
        assertThat(chunkRepository.countByDocument(afterFailure)).isEqualTo(originalChunkCount);
        assertThat(indexCleanupService.verifyRepositoryConsistency(repositoryRoot, "backend").consistent()).isTrue();
    }

    private void insertOrphanChunk() {
        jdbcTemplate.execute("set referential_integrity false");
        jdbcTemplate.update(
                """
                        insert into chunks (id, document_id, chunk_index, content, start_line, end_line, char_count, created_at)
                        values (?, ?, 0, 'orphan', 1, 1, 6, ?)
                        """,
                UUID.randomUUID(),
                UUID.randomUUID(),
                Timestamp.from(Instant.parse("2026-05-08T00:00:00Z"))
        );
        jdbcTemplate.execute("set referential_integrity true");
    }

    private void insertDocument(
            String repositoryRoot,
            String profile,
            String path,
            String contentHash,
            Instant createdAt,
            Instant indexedAt,
            Instant lastSeenAt
    ) {
        jdbcTemplate.update(
                """
                        insert into documents (id, repository_root, profile, path, content_hash, created_at, indexed_at, last_seen_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                UUID.randomUUID(),
                repositoryRoot,
                profile,
                path,
                contentHash,
                Timestamp.from(createdAt),
                Timestamp.from(indexedAt),
                Timestamp.from(lastSeenAt)
        );
    }

    private void dropDocumentScopeUniqueConstraint() {
        jdbcTemplate.execute("alter table documents drop constraint uk_documents_repository_profile_path");
    }

    private void addDocumentScopeUniqueConstraint() {
        jdbcTemplate.execute("""
                alter table documents
                add constraint uk_documents_repository_profile_path unique (repository_root, profile, path)
                """);
    }
}
