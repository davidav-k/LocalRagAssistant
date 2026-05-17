package com.daff.localrag.integration;

import com.daff.localrag.contextpack.ContextPackResult;
import com.daff.localrag.contextpack.ContextPackService;
import com.daff.localrag.indexing.DocumentEntity;
import com.daff.localrag.indexing.RepositoryIndexingService;
import com.daff.localrag.indexing.RepositoryIndexingSummary;
import com.daff.localrag.retrieval.RetrievalMode;
import com.daff.localrag.retrieval.RetrievalResult;
import com.daff.localrag.retrieval.RetrievalService;
import com.daff.localrag.scanner.ScanProfile;
import com.daff.localrag.testsupport.IntegrationDatabaseTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static com.daff.localrag.testsupport.RepositoryFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class IndexRetrieveContextPackLifecycleIntegrationTest extends IntegrationDatabaseTestSupport {

    @TempDir
    Path tempDir;

    @Autowired
    private RepositoryIndexingService repositoryIndexingService;

    @Autowired
    private RetrievalService retrievalService;

    @Autowired
    private ContextPackService contextPackService;

    @Test
    void indexesRetrievesBuildsContextPackAndCleansUpRepositoryScopeDeterministically() throws Exception {
        Path repo = createRepository(tempDir, "repo");
        Path appFile = writeFile(
                repo,
                "src/main/java/com/example/App.java",
                "class App {\n  void lifecycleNeedle() {}\n}\n"
        );
        writeFile(repo, "src/main/java/com/example/Helper.java", "class Helper {}\n");
        writeFile(repo, "README.md", "lifecycleNeedle docs filtered by backend profile\n");
        String repositoryRoot = canonicalRoot(repo);

        RepositoryIndexingSummary firstIndex = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(firstIndex.repositoryRoot()).isEqualTo(repositoryRoot);
        assertThat(firstIndex.scannedFiles()).isEqualTo(2);
        assertThat(firstIndex.indexedFiles()).isEqualTo(2);
        assertThat(firstIndex.totalChunks()).isEqualTo(2);
        assertThat(firstIndex.totalEmbeddings()).isZero();
        assertThat(documentRepository.countByRepositoryRootAndProfile(repositoryRoot, "backend")).isEqualTo(2);

        DocumentEntity appDocument = documentRepository
                .findByRepositoryRootAndProfileAndPath(
                        repositoryRoot,
                        "backend",
                        "src/main/java/com/example/App.java"
                )
                .orElseThrow();
        String firstHash = appDocument.getContentHash();
        assertThat(firstHash).hasSize(64);
        assertThat(chunkRepository.countByDocument(appDocument)).isEqualTo(1);

        RepositoryIndexingSummary unchangedIndex = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(unchangedIndex.indexedFiles()).isZero();
        assertThat(unchangedIndex.updatedFiles()).isZero();
        assertThat(unchangedIndex.unchangedFiles()).isEqualTo(2);
        assertThat(unchangedIndex.deletedFiles()).isZero();
        assertThat(unchangedIndex.totalChunks()).isEqualTo(2);

        RetrievalResult retrieval = retrievalService.retrieve(
                "lifecycleNeedle",
                5,
                RetrievalMode.KEYWORD,
                repositoryRoot,
                "backend"
        );

        assertThat(retrieval.resultsCount()).isEqualTo(1);
        assertThat(retrieval.chunks().getFirst().repositoryRoot()).isEqualTo(normalizePath(repositoryRoot));
        assertThat(retrieval.chunks().getFirst().profile()).isEqualTo("backend");
        assertThat(retrieval.chunks().getFirst().path()).isEqualTo("src/main/java/com/example/App.java");

        ContextPackResult firstPack = contextPackService.generate(
                "lifecycleNeedle",
                5,
                RetrievalMode.KEYWORD,
                repositoryRoot,
                "backend"
        );
        ContextPackResult secondPack = contextPackService.generate(
                "lifecycleNeedle",
                5,
                RetrievalMode.KEYWORD,
                repositoryRoot,
                "backend"
        );

        assertThat(firstPack.markdown()).isEqualTo(secondPack.markdown());
        assertThat(firstPack.markdown())
                .contains("# Context Pack")
                .contains("Repository: `%s`".formatted(repositoryRoot))
                .contains("Profile: `backend`")
                .contains("## File: `src/main/java/com/example/App.java`")
                .contains("```java\nclass App");

        writeFile(repo, "src/main/java/com/example/App.java", "class App {\n  void changedNeedle() {}\n}\n");

        RepositoryIndexingSummary changedIndex = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        DocumentEntity changedDocument = documentRepository
                .findByRepositoryRootAndProfileAndPath(
                        repositoryRoot,
                        "backend",
                        "src/main/java/com/example/App.java"
                )
                .orElseThrow();
        assertThat(changedIndex.updatedFiles()).isEqualTo(1);
        assertThat(changedDocument.getContentHash()).isNotEqualTo(firstHash);
        assertThat(retrievalService.retrieve("lifecycleNeedle", 5, RetrievalMode.KEYWORD, repositoryRoot, "backend")
                .resultsCount()).isZero();
        assertThat(retrievalService.retrieve("changedNeedle", 5, RetrievalMode.KEYWORD, repositoryRoot, "backend")
                .resultsCount()).isEqualTo(1);

        Files.delete(appFile);

        RepositoryIndexingSummary cleanup = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(cleanup.deletedFiles()).isEqualTo(1);
        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath(
                repositoryRoot,
                "backend",
                "src/main/java/com/example/App.java"
        )).isEmpty();
        assertThat(chunkRepository.countByRepositoryRootAndProfile(repositoryRoot, "backend")).isEqualTo(1);
    }

    @Test
    void fullLifecycleKeepsRepositoryScopesIsolatedForIdenticalRelativePaths() throws Exception {
        Path repoOne = createRepository(tempDir, "repo-one");
        Path repoTwo = createRepository(tempDir, "repo-two");
        writeFile(repoOne, "src/main/java/com/example/App.java", "class App { String value = \"scopeOneNeedle\"; }\n");
        writeFile(repoTwo, "src/main/java/com/example/App.java", "class App { String value = \"scopeTwoNeedle\"; }\n");
        String repoOneRoot = canonicalRoot(repoOne);
        String repoTwoRoot = canonicalRoot(repoTwo);

        repositoryIndexingService.indexRepository(repoOne, ScanProfile.BACKEND);
        repositoryIndexingService.indexRepository(repoTwo, ScanProfile.BACKEND);

        RetrievalResult repoTwoResult = retrievalService.retrieve(
                "scopeTwoNeedle",
                5,
                RetrievalMode.KEYWORD,
                repoTwoRoot,
                "backend"
        );
        ContextPackResult repoTwoPack = contextPackService.generate(
                "scopeTwoNeedle",
                5,
                RetrievalMode.KEYWORD,
                repoTwoRoot,
                "backend"
        );

        assertThat(documentRepository.countByRepositoryRootAndProfile(repoOneRoot, "backend")).isEqualTo(1);
        assertThat(documentRepository.countByRepositoryRootAndProfile(repoTwoRoot, "backend")).isEqualTo(1);
        assertThat(repoTwoResult.chunks())
                .extracting(chunk -> List.of(chunk.repositoryRoot(), chunk.path()))
                .containsExactly(List.of(normalizePath(repoTwoRoot), "src/main/java/com/example/App.java"));
        assertThat(repoTwoPack.markdown())
                .contains("Repository: `%s`".formatted(repoTwoRoot))
                .doesNotContain(repoOneRoot)
                .contains("scopeTwoNeedle");
    }

    private String normalizePath(String path) {
        return path.replace('\\', '/');
    }

}
