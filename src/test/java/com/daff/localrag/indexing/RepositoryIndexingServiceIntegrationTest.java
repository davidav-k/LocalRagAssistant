package com.daff.localrag.indexing;

import com.daff.localrag.scanner.ScanProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class RepositoryIndexingServiceIntegrationTest {

    @TempDir
    Path tempDir;

    @Autowired
    private RepositoryIndexingService repositoryIndexingService;

    @Autowired
    private IndexingService indexingService;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private ChunkRepository chunkRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        chunkRepository.deleteAll();
        documentRepository.deleteAll();
    }

    @Test
    void indexesRepositorySkipsUnchangedFilesAndReindexesChangedFiles() throws Exception {
        Path repo = tempDir.resolve("repo");
        Path sourceFile = repo.resolve("src/main/java/com/example/App.java");
        Files.createDirectories(sourceFile.getParent());
        Files.writeString(sourceFile, "class App {\n  void run() {}\n}\n");
        Files.writeString(repo.resolve("README.md"), "# Notes\n");

        RepositoryIndexingSummary firstResult = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);
        String repositoryRoot = repo.toRealPath().toString();

        assertThat(firstResult.repositoryRoot()).isEqualTo(repositoryRoot);
        assertThat(firstResult.profile()).isEqualTo("backend");
        assertThat(firstResult.scannedFiles()).isEqualTo(1);
        assertThat(firstResult.indexedFiles()).isEqualTo(1);
        assertThat(firstResult.updatedFiles()).isZero();
        assertThat(firstResult.unchangedFiles()).isZero();
        assertThat(firstResult.deletedFiles()).isZero();
        assertThat(firstResult.skippedFiles()).isZero();
        assertThat(firstResult.totalChunks()).isGreaterThan(0);
        assertThat(firstResult.totalEmbeddings()).isZero();
        assertThat(firstResult.batchCount()).isEqualTo(1);
        assertThat(firstResult.cleanupDurationMs()).isGreaterThanOrEqualTo(0);
        assertThat(firstResult.averageChunksPerFile()).isEqualTo(1.0);
        assertThat(firstResult.indexingRateFilesPerSecond()).isGreaterThan(0.0);
        DocumentEntity indexedDocument = documentRepository
                .findByRepositoryRootAndProfileAndPath(
                        repositoryRoot,
                        "backend",
                        "src/main/java/com/example/App.java"
                )
                .orElseThrow();
        assertThat(indexedDocument.getRepositoryRoot()).isEqualTo(repositoryRoot);
        assertThat(indexedDocument.getProfile()).isEqualTo("backend");
        assertThat(indexedDocument.getPath()).isEqualTo("src/main/java/com/example/App.java");
        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath(
                repositoryRoot,
                "backend",
                sourceFile.toString()
        )).isEmpty();
        assertThat(documentRepository.count()).isEqualTo(1);
        assertThat(chunkRepository.count()).isGreaterThan(0);

        RepositoryIndexingSummary secondResult = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(secondResult.indexedFiles()).isZero();
        assertThat(secondResult.updatedFiles()).isZero();
        assertThat(secondResult.unchangedFiles()).isEqualTo(1);
        assertThat(secondResult.deletedFiles()).isZero();
        assertThat(secondResult.skippedFiles()).isZero();
        assertThat(secondResult.totalEmbeddings()).isZero();
        assertThat(secondResult.batchCount()).isZero();
        assertThat(documentRepository.count()).isEqualTo(1);

        DocumentEntity beforeChange = documentRepository
                .findByRepositoryRootAndProfileAndPath(
                        repositoryRoot,
                        "backend",
                        "src/main/java/com/example/App.java"
                )
                .orElseThrow();
        List<UUID> originalChunkIds = chunkRepository.findByDocumentOrderByChunkIndex(beforeChange).stream()
                .map(ChunkEntity::getId)
                .toList();

        Files.writeString(sourceFile, "class App {\n  void changed() {}\n}\n");

        RepositoryIndexingSummary changedResult = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(changedResult.indexedFiles()).isZero();
        assertThat(changedResult.updatedFiles()).isEqualTo(1);
        assertThat(changedResult.unchangedFiles()).isZero();
        assertThat(changedResult.deletedFiles()).isZero();
        assertThat(changedResult.skippedFiles()).isZero();
        assertThat(changedResult.totalEmbeddings()).isZero();
        assertThat(changedResult.batchCount()).isEqualTo(1);
        assertThat(documentRepository.count()).isEqualTo(1);
        assertThat(chunkRepository.count()).isGreaterThan(0);
        DocumentEntity afterChange = documentRepository
                .findByRepositoryRootAndProfileAndPath(
                        repositoryRoot,
                        "backend",
                        "src/main/java/com/example/App.java"
                )
                .orElseThrow();
        assertThat(chunkRepository.findByDocumentOrderByChunkIndex(afterChange))
                .extracting(ChunkEntity::getId)
                .doesNotContainAnyElementsOf(originalChunkIds);
    }

    @Test
    void cleansUpDeletedFilesAndCascadesChunks() throws Exception {
        Path repo = tempDir.resolve("cleanup-repo");
        Path sourceFile = repo.resolve("src/main/java/com/example/App.java");
        Files.createDirectories(sourceFile.getParent());
        Files.writeString(sourceFile, "class App {}\n");

        repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);
        String repositoryRoot = repo.toRealPath().toString();
        DocumentEntity document = documentRepository
                .findByRepositoryRootAndProfileAndPath(
                        repositoryRoot,
                        "backend",
                        "src/main/java/com/example/App.java"
                )
                .orElseThrow();
        assertThat(chunkRepository.countByDocument(document)).isGreaterThan(0);

        Files.delete(sourceFile);

        RepositoryIndexingSummary cleanupResult = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(cleanupResult.scannedFiles()).isZero();
        assertThat(cleanupResult.deletedFiles()).isEqualTo(1);
        assertThat(cleanupResult.totalChunks()).isZero();
        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath(
                repositoryRoot,
                "backend",
                "src/main/java/com/example/App.java"
        )).isEmpty();
        assertThat(chunkRepository.count()).isZero();
    }

    @Test
    void blankRepositoryFilesAreSkippedWithoutCreatingEmptyDocuments() throws Exception {
        Path repo = tempDir.resolve("blank-file-repo");
        Path sourceFile = repo.resolve("src/main/java/com/example/Blank.java");
        Files.createDirectories(sourceFile.getParent());
        Files.writeString(sourceFile, "   \n\t\n");

        RepositoryIndexingSummary result = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(result.scannedFiles()).isEqualTo(1);
        assertThat(result.indexedFiles()).isZero();
        assertThat(result.updatedFiles()).isZero();
        assertThat(result.unchangedFiles()).isZero();
        assertThat(result.skippedFiles()).isEqualTo(1);
        assertThat(result.totalChunks()).isZero();
        assertThat(documentRepository.count()).isZero();
        assertThat(chunkRepository.count()).isZero();
    }

    @Test
    void fileChangedToBlankRemovesExistingDocumentAndChunks() throws Exception {
        Path repo = tempDir.resolve("blank-update-repo");
        Path sourceFile = repo.resolve("src/main/java/com/example/App.java");
        Files.createDirectories(sourceFile.getParent());
        Files.writeString(sourceFile, "class App {}\n");
        String repositoryRoot = repo.toRealPath().toString();

        repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);
        assertThat(documentRepository.countByRepositoryRootAndProfile(repositoryRoot, "backend")).isEqualTo(1);
        assertThat(chunkRepository.countByRepositoryRootAndProfile(repositoryRoot, "backend")).isGreaterThan(0);

        Files.writeString(sourceFile, "\n\n");

        RepositoryIndexingSummary result = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(result.scannedFiles()).isEqualTo(1);
        assertThat(result.skippedFiles()).isEqualTo(1);
        assertThat(result.deletedFiles()).isZero();
        assertThat(result.totalChunks()).isZero();
        assertThat(documentRepository.countByRepositoryRootAndProfile(repositoryRoot, "backend")).isZero();
        assertThat(chunkRepository.countByRepositoryRootAndProfile(repositoryRoot, "backend")).isZero();
    }

    @Test
    void repositoryIndexingCleansOrphanChunksDuringSync() throws Exception {
        Path repo = tempDir.resolve("orphan-cleanup-repo");
        Path sourceFile = repo.resolve("src/main/java/com/example/App.java");
        Files.createDirectories(sourceFile.getParent());
        Files.writeString(sourceFile, "class App {}\n");
        UUID orphanChunkId = UUID.randomUUID();

        jdbcTemplate.execute("set referential_integrity false");
        jdbcTemplate.update(
                """
                        insert into chunks (id, document_id, chunk_index, content, start_line, end_line, char_count, created_at)
                        values (?, ?, 0, 'orphan', 1, 1, 6, ?)
                        """,
                orphanChunkId,
                UUID.randomUUID(),
                Timestamp.from(Instant.parse("2026-05-08T00:00:00Z"))
        );
        jdbcTemplate.execute("set referential_integrity true");

        RepositoryIndexingSummary result = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(result.deletedFiles()).isZero();
        assertThat(chunkRepository.countOrphanChunks()).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from chunks where id = ?",
                Long.class,
                orphanChunkId
        )).isZero();
    }

    @Test
    void indexesManyFilesIncrementallyAndReportsStatistics() throws Exception {
        Path repo = tempDir.resolve("large-repo");
        Path sourceRoot = repo.resolve("src/main/java/com/example");
        Files.createDirectories(sourceRoot);
        for (int index = 0; index < 125; index++) {
            Files.writeString(sourceRoot.resolve("App%03d.java".formatted(index)), "class App%03d {}\n".formatted(index));
        }

        RepositoryIndexingSummary result = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(result.scannedFiles()).isEqualTo(125);
        assertThat(result.indexedFiles()).isEqualTo(125);
        assertThat(result.updatedFiles()).isZero();
        assertThat(result.unchangedFiles()).isZero();
        assertThat(result.deletedFiles()).isZero();
        assertThat(result.skippedFiles()).isZero();
        assertThat(result.totalChunks()).isEqualTo(125);
        assertThat(result.totalEmbeddings()).isZero();
        assertThat(result.batchCount()).isEqualTo(125);
        assertThat(result.cleanupDurationMs()).isGreaterThanOrEqualTo(0);
        assertThat(result.averageChunksPerFile()).isEqualTo(1.0);
        assertThat(result.indexingRateFilesPerSecond()).isGreaterThan(0.0);
        assertThat(documentRepository.countByRepositoryRootAndProfile(
                repo.toRealPath().toString(),
                "backend"
        )).isEqualTo(125);
    }

    @Test
    void batchesLargeFileAndKeepsRepeatedRunCountersDeterministic() throws Exception {
        Path repo = tempDir.resolve("batched-repo");
        Path sourceFile = repo.resolve("src/main/java/com/example/Batched.java");
        Files.createDirectories(sourceFile.getParent());
        Files.writeString(sourceFile, repeatedLongLines("class Batched { String value = \"alpha\"; }", 205));

        RepositoryIndexingSummary firstResult = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(firstResult.scannedFiles()).isEqualTo(1);
        assertThat(firstResult.indexedFiles()).isEqualTo(1);
        assertThat(firstResult.updatedFiles()).isZero();
        assertThat(firstResult.unchangedFiles()).isZero();
        assertThat(firstResult.deletedFiles()).isZero();
        assertThat(firstResult.skippedFiles()).isZero();
        assertThat(firstResult.totalChunks()).isEqualTo(205);
        assertThat(firstResult.batchCount()).isEqualTo(3);
        assertThat(firstResult.averageChunksPerFile()).isEqualTo(205.0);

        RepositoryIndexingSummary secondResult = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(secondResult.scannedFiles()).isEqualTo(1);
        assertThat(secondResult.indexedFiles()).isZero();
        assertThat(secondResult.updatedFiles()).isZero();
        assertThat(secondResult.unchangedFiles()).isEqualTo(1);
        assertThat(secondResult.deletedFiles()).isZero();
        assertThat(secondResult.skippedFiles()).isZero();
        assertThat(secondResult.totalChunks()).isEqualTo(205);
        assertThat(secondResult.batchCount()).isZero();

        Files.writeString(sourceFile, repeatedLongLines("class Batched { String value = \"beta\"; }", 205));

        RepositoryIndexingSummary thirdResult = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(thirdResult.scannedFiles()).isEqualTo(1);
        assertThat(thirdResult.indexedFiles()).isZero();
        assertThat(thirdResult.updatedFiles()).isEqualTo(1);
        assertThat(thirdResult.unchangedFiles()).isZero();
        assertThat(thirdResult.deletedFiles()).isZero();
        assertThat(thirdResult.skippedFiles()).isZero();
        assertThat(thirdResult.totalChunks()).isEqualTo(205);
        assertThat(thirdResult.batchCount()).isEqualTo(3);
        assertThat(documentRepository.countByRepositoryRootAndProfile(
                repo.toRealPath().toString(),
                "backend"
        )).isEqualTo(1);
        assertThat(chunkRepository.count()).isEqualTo(205);
    }

    @Test
    void cleanupIsIsolatedByRepositoryRootAndProfile() throws Exception {
        Path repoOne = tempDir.resolve("repo-one");
        Path repoTwo = tempDir.resolve("repo-two");
        Path repoOneFile = repoOne.resolve("src/main/java/com/example/App.java");
        Path repoTwoFile = repoTwo.resolve("src/main/java/com/example/App.java");
        Path repoOneReadme = repoOne.resolve("README.md");
        Files.createDirectories(repoOneFile.getParent());
        Files.createDirectories(repoTwoFile.getParent());
        Files.writeString(repoOneFile, "class AppOne {}\n");
        Files.writeString(repoTwoFile, "class AppTwo {}\n");
        Files.writeString(repoOneReadme, "# Repo one docs\n");

        repositoryIndexingService.indexRepository(repoOne, ScanProfile.BACKEND);
        repositoryIndexingService.indexRepository(repoTwo, ScanProfile.BACKEND);
        repositoryIndexingService.indexRepository(repoOne, ScanProfile.DOCS);
        String repoOneRoot = repoOne.toRealPath().toString();
        String repoTwoRoot = repoTwo.toRealPath().toString();

        Files.delete(repoOneFile);
        RepositoryIndexingSummary cleanupResult = repositoryIndexingService.indexRepository(repoOne, ScanProfile.BACKEND);

        assertThat(cleanupResult.deletedFiles()).isEqualTo(1);
        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath(
                repoOneRoot,
                "backend",
                "src/main/java/com/example/App.java"
        )).isEmpty();
        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath(
                repoTwoRoot,
                "backend",
                "src/main/java/com/example/App.java"
        )).isPresent();
        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath(
                repoOneRoot,
                "docs",
                "README.md"
        )).isPresent();
    }

    @Test
    void unchangedFileUpdatesLastSeenAtWithoutChangingIndexedAt() {
        String repositoryRoot = "/repos/sync";
        String path = "src/Main.java";
        Instant firstSeenAt = Instant.parse("2026-05-08T00:00:00Z");
        Instant secondSeenAt = Instant.parse("2026-05-08T00:01:00Z");

        indexingService.index(repositoryRoot, "backend", path, "class Main {}\n", firstSeenAt);
        DocumentEntity firstDocument = documentRepository
                .findByRepositoryRootAndProfileAndPath(repositoryRoot, "backend", path)
                .orElseThrow();
        Instant indexedAt = firstDocument.getIndexedAt();

        indexingService.index(repositoryRoot, "backend", path, "class Main {}\n", secondSeenAt);
        DocumentEntity secondDocument = documentRepository
                .findByRepositoryRootAndProfileAndPath(repositoryRoot, "backend", path)
                .orElseThrow();

        assertThat(secondDocument.getIndexedAt()).isEqualTo(indexedAt);
        assertThat(secondDocument.getLastSeenAt()).isEqualTo(secondSeenAt);
    }

    private String repeatedLongLines(String prefix, int count) {
        String padding = "x".repeat(2_850);
        return IntStream.range(0, count)
                .mapToObj(index -> prefix + " // " + index + padding)
                .collect(Collectors.joining("\n"));
    }
}
