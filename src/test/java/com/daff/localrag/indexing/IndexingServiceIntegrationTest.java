package com.daff.localrag.indexing;

import com.daff.localrag.chunking.ChunkingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest
class IndexingServiceIntegrationTest {

    @Autowired
    private IndexingService indexingService;

    @Autowired
    private DocumentRepository documentRepository;

    @MockitoSpyBean
    private ChunkRepository chunkRepository;

    @MockitoSpyBean
    private ChunkEmbeddingWriter chunkEmbeddingWriter;

    @MockitoSpyBean
    private ChunkingService chunkingService;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void setUp() {
        chunkRepository.deleteAll();
        documentRepository.deleteAll();
        reset(chunkRepository, chunkEmbeddingWriter, chunkingService, clock);
        when(clock.instant()).thenReturn(Instant.parse("2026-05-08T00:00:00Z"));
    }

    @Test
    void indexesSkipsSameHashAndReindexesChangedContent() {
        String path = "src/Main.java";
        String originalContent = repeatedLines("class Main { void run() {} }", 180);

        IndexingResult firstResult = indexingService.index(path, originalContent);

        DocumentEntity document = documentRepository.findByRepositoryRootAndProfileAndPath("manual", "all", path)
                .orElseThrow();
        List<ChunkEntity> originalChunks = chunkRepository.findByDocumentOrderByChunkIndex(document);

        assertThat(firstResult.indexed()).isTrue();
        assertThat(firstResult.skipped()).isFalse();
        assertThat(firstResult.chunksStored()).isEqualTo(originalChunks.size());
        assertThat(firstResult.embeddingsStored()).isZero();
        assertThat(originalChunks).isNotEmpty();
        verifyNoInteractions(chunkEmbeddingWriter);
        assertThat(documentRepository.count()).isEqualTo(1);

        reset(chunkingService, chunkEmbeddingWriter);
        IndexingResult unchangedResult = indexingService.index(path, originalContent);

        assertThat(unchangedResult.indexed()).isFalse();
        assertThat(unchangedResult.skipped()).isFalse();
        assertThat(unchangedResult.unchanged()).isTrue();
        assertThat(unchangedResult.chunksStored()).isZero();
        assertThat(documentRepository.count()).isEqualTo(1);
        assertThat(chunkRepository.countByDocument(document)).isEqualTo(originalChunks.size());
        verifyNoInteractions(chunkingService, chunkEmbeddingWriter);

        String changedContent = repeatedLines("class Main { void changed() {} }", 40);
        IndexingResult changedResult = indexingService.index(path, changedContent);

        DocumentEntity changedDocument = documentRepository.findByRepositoryRootAndProfileAndPath("manual", "all", path)
                .orElseThrow();
        List<ChunkEntity> changedChunks = chunkRepository.findByDocumentOrderByChunkIndex(changedDocument);

        assertThat(changedResult.indexed()).isTrue();
        assertThat(changedResult.skipped()).isFalse();
        assertThat(changedResult.chunksStored()).isEqualTo(changedChunks.size());
        assertThat(documentRepository.count()).isEqualTo(1);
        assertThat(changedChunks).hasSize(1);
        assertThat(changedDocument.getContentHash()).isNotEqualTo(document.getContentHash());
    }

    @Test
    void storesDeterministicSha256ContentHashAndUpdatesTimestampsByChangeState() throws Exception {
        String repositoryRoot = "/repos/hash";
        String path = "src/Main.java";
        String originalContent = "class Main {}\n";
        Instant firstSeenAt = Instant.parse("2026-05-08T00:00:00Z");
        Instant secondSeenAt = Instant.parse("2026-05-08T00:01:00Z");
        Instant thirdSeenAt = Instant.parse("2026-05-08T00:02:00Z");

        indexingService.index(repositoryRoot, "backend", path, originalContent, firstSeenAt);
        DocumentEntity firstDocument = documentRepository
                .findByRepositoryRootAndProfileAndPath(repositoryRoot, "backend", path)
                .orElseThrow();
        String originalHash = firstDocument.getContentHash();
        Instant originalIndexedAt = firstDocument.getIndexedAt();

        assertThat(originalHash)
                .isEqualTo("120b3a6597dbb526195b51ab28ea69b6486258e8317fe2695fc8263b1d1b932f");
        assertThat(firstDocument.getLastSeenAt()).isEqualTo(firstSeenAt);

        IndexingResult unchangedResult = indexingService.index(repositoryRoot, "backend", path, originalContent, secondSeenAt);
        DocumentEntity unchangedDocument = documentRepository
                .findByRepositoryRootAndProfileAndPath(repositoryRoot, "backend", path)
                .orElseThrow();

        assertThat(unchangedResult.skipped()).isFalse();
        assertThat(unchangedResult.unchanged()).isTrue();
        assertThat(unchangedDocument.getContentHash()).isEqualTo(originalHash);
        assertThat(unchangedDocument.getIndexedAt()).isEqualTo(originalIndexedAt);
        assertThat(unchangedDocument.getLastSeenAt()).isEqualTo(secondSeenAt);

        Instant changedIndexedAt = Instant.parse("2026-05-08T00:00:01Z");
        when(clock.instant()).thenReturn(changedIndexedAt);
        IndexingResult changedResult = indexingService.index(
                repositoryRoot,
                "backend",
                path,
                "class Main { void changed() {} }\n",
                thirdSeenAt
        );
        DocumentEntity changedDocument = documentRepository
                .findByRepositoryRootAndProfileAndPath(repositoryRoot, "backend", path)
                .orElseThrow();

        assertThat(changedResult.updated()).isTrue();
        assertThat(changedDocument.getContentHash()).isNotEqualTo(originalHash);
        assertThat(changedDocument.getIndexedAt()).isEqualTo(changedIndexedAt);
        assertThat(changedDocument.getIndexedAt()).isAfter(originalIndexedAt);
        assertThat(changedDocument.getLastSeenAt()).isEqualTo(thirdSeenAt);
    }

    @Test
    void indexesSameRelativePathInDifferentRepositoryScopesAndMarksUnchangedOnlyWithinScope() {
        String path = "src/Main.java";
        String content = "class Main {\n  void scoped() {}\n}\n";

        IndexingResult firstRepoResult = indexingService.index("/repos/one", "backend", path, content);
        IndexingResult secondRepoResult = indexingService.index("/repos/two", "backend", path, content);

        assertThat(firstRepoResult.indexed()).isTrue();
        assertThat(secondRepoResult.indexed()).isTrue();
        assertThat(documentRepository.count()).isEqualTo(2);
        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath("/repos/one", "backend", path))
                .isPresent();
        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath("/repos/two", "backend", path))
                .isPresent();

        IndexingResult unchangedResult = indexingService.index("/repos/one", "backend", path, content);

        assertThat(unchangedResult.indexed()).isFalse();
        assertThat(unchangedResult.skipped()).isFalse();
        assertThat(unchangedResult.unchanged()).isTrue();
        assertThat(documentRepository.count()).isEqualTo(2);
    }

    @Test
    void reindexRollbackKeepsExistingChunksAndHashWhenSavingNewChunksFails() {
        String path = "src/Rollback.java";
        String originalContent = repeatedLines("class Rollback { void run() {} }", 180);
        indexingService.index(path, originalContent);

        DocumentEntity originalDocument = documentRepository.findByRepositoryRootAndProfileAndPath("manual", "all", path)
                .orElseThrow();
        String originalHash = originalDocument.getContentHash();
        List<ChunkEntity> originalChunks = chunkRepository.findByDocumentOrderByChunkIndex(originalDocument);

        doThrow(new RuntimeException("forced chunk save failure"))
                .when(chunkRepository)
                .saveAll(any());

        assertThatThrownBy(() -> indexingService.index(
                path,
                repeatedLines("class Rollback { void changed() {} }", 40)
        ))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("forced chunk save failure");

        DocumentEntity documentAfterRollback = documentRepository
                .findByRepositoryRootAndProfileAndPath("manual", "all", path)
                .orElseThrow();
        List<ChunkEntity> chunksAfterRollback = chunkRepository.findByDocumentOrderByChunkIndex(documentAfterRollback);

        assertThat(documentAfterRollback.getContentHash()).isEqualTo(originalHash);
        assertThat(chunksAfterRollback)
                .extracting(ChunkEntity::getContent)
                .containsExactlyElementsOf(originalChunks.stream()
                        .map(ChunkEntity::getContent)
                        .toList());
    }

    @Test
    void newDocumentRollbackDoesNotPersistDocumentWhenSavingChunksFails() {
        String path = "src/NewDocumentRollback.java";

        doThrow(new RuntimeException("forced chunk save failure"))
                .when(chunkRepository)
                .saveAll(any());

        assertThatThrownBy(() -> indexingService.index(
                path,
                repeatedLines("class NewDocumentRollback { void run() {} }", 40)
        ))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("forced chunk save failure");

        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath("manual", "all", path)).isEmpty();
    }

    private String repeatedLines(String line, int count) {
        return IntStream.range(0, count)
                .mapToObj(index -> line)
                .collect(Collectors.joining("\n"));
    }
}
