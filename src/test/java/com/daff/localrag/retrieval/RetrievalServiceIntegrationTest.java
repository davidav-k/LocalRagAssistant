package com.daff.localrag.retrieval;

import com.daff.localrag.indexing.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class RetrievalServiceIntegrationTest {

    @Autowired
    private RetrievalService retrievalService;

    @Autowired
    private IndexingService indexingService;

    @Autowired
    private ChunkRepository chunkRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @BeforeEach
    void setUp() {
        chunkRepository.deleteAll();
        documentRepository.deleteAll();
    }

    @Test
    void retrievesMatchingChunksOrderedByScorePathAndChunkIndex() {
        indexingService.index("src/zeta/Low.java", "class Low {\n  void needle() {}\n}\n");
        indexingService.index("src/alpha/Low.java", "class Alpha {\n  void needle() {}\n}\n");
        indexingService.index("src/high/High.java", "needle Needle NEEDLE\n");
        indexingService.index("docs/NoMatch.md", "no matching keyword here\n");

        RetrievalResult result = retrievalService.retrieve("needle", 10);

        assertThat(result.query()).isEqualTo("needle");
        assertThat(result.limit()).isEqualTo(10);
        assertThat(result.mode()).isEqualTo(RetrievalMode.KEYWORD);
        assertThat(result.resultsCount()).isEqualTo(3);
        assertThat(result.chunks())
                .extracting(RetrievedChunk::path)
                .containsExactly(
                        "src/high/High.java",
                        "src/alpha/Low.java",
                        "src/zeta/Low.java"
                );
        assertThat(result.chunks())
                .extracting(RetrievedChunk::score)
                .containsExactly(1.0, 0.333333, 0.333333);
    }

    @Test
    void retrievesKeywordMatchesOnlyFromRequestedRepositoryScope() {
        indexingService.index("/repos/one", "backend", "src/Main.java", "needle from first repository\n");
        indexingService.index("/repos/two", "backend", "src/Main.java", "needle from second repository\n");
        indexingService.index("/repos/one", "docs", "src/Main.java", "needle from docs profile\n");

        RetrievalResult result = retrievalService.retrieve("needle", 10, RetrievalMode.KEYWORD, "/repos/two", "backend");

        assertThat(result.mode()).isEqualTo(RetrievalMode.KEYWORD);
        assertThat(result.resultsCount()).isEqualTo(1);
        RetrievedChunk chunk = result.chunks().getFirst();
        assertThat(chunk.repositoryRoot()).isEqualTo("/repos/two");
        assertThat(chunk.profile()).isEqualTo("backend");
        assertThat(chunk.path()).isEqualTo("src/Main.java");
        assertThat(chunk.content()).contains("second repository");
    }

    @Test
    void returnsEmptyResultForNonMatchingQuery() {
        indexingService.index("src/Main.java", "class Main {\n  void run() {}\n}\n");

        RetrievalResult result = retrievalService.retrieve("missing", 5);

        assertThat(result.mode()).isEqualTo(RetrievalMode.KEYWORD);
        assertThat(result.resultsCount()).isZero();
        assertThat(result.chunks()).isEmpty();
    }

    @Test
    void omittedModeUsesKeywordRetrieval() {
        indexingService.index("src/Main.java", "class Main {\n  void needle() {}\n}\n");

        RetrievalResult result = retrievalService.retrieve("needle", 5, (String) null);

        assertThat(result.mode()).isEqualTo(RetrievalMode.KEYWORD);
        assertThat(result.resultsCount()).isEqualTo(1);
        assertThat(result.chunks().getFirst().path()).isEqualTo("src/Main.java");
    }

    @Test
    void semanticModeRequiresEmbeddingsToBeEnabled() {
        assertThatThrownBy(() -> retrievalService.retrieve("needle", 5, "semantic"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Semantic retrieval requires embeddings to be enabled.");
    }

    @Test
    void hybridModeRequiresEmbeddingsToBeEnabled() {
        assertThatThrownBy(() -> retrievalService.retrieve("needle", 5, "hybrid"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Hybrid retrieval requires embeddings to be enabled.");
    }

    @Test
    void respectsLimit() {
        indexingService.index("src/One.java", "needle one\n");
        indexingService.index("src/Two.java", "needle two\n");
        indexingService.index("src/Three.java", "needle three\n");

        RetrievalResult result = retrievalService.retrieve("needle", 2);

        assertThat(result.resultsCount()).isEqualTo(2);
        assertThat(result.chunks())
                .extracting(RetrievedChunk::path)
                .containsExactly("src/One.java", "src/Three.java");
    }

    @Test
    void repeatedKeywordRetrievalUsesStableTieBreaking() {
        indexingService.index("src/B.java", "needle beta\n");
        indexingService.index("src/A.java", "needle alpha\n");

        RetrievalResult first = retrievalService.retrieve("needle", 10);
        RetrievalResult second = retrievalService.retrieve("needle", 10);

        assertThat(first.chunks())
                .extracting(RetrievedChunk::path, RetrievedChunk::chunkIndex)
                .containsExactlyElementsOf(second.chunks().stream()
                        .map(chunk -> org.assertj.core.groups.Tuple.tuple(chunk.path(), chunk.chunkIndex()))
                        .toList());
        assertThat(first.chunks())
                .extracting(RetrievedChunk::path)
                .containsExactly("src/A.java", "src/B.java");
    }

    @Test
    void suppressesExactDuplicateChunkContent() {
        indexingService.index("src/A.java", "needle duplicate\n");
        indexingService.index("src/B.java", "needle duplicate\n");
        indexingService.index("src/C.java", "needle unique\n");

        RetrievalResult result = retrievalService.retrieve("needle", 10);

        assertThat(result.chunks())
                .extracting(RetrievedChunk::path)
                .containsExactly("src/A.java", "src/C.java");
    }

    @Test
    void suppressesNearDuplicateChunkContentDeterministically() {
        indexingService.index("src/A.java", "needle alpha beta gamma delta epsilon\n");
        indexingService.index("src/B.java", "needle alpha beta gamma delta epsilon zeta\n");
        indexingService.index("src/C.java", "needle distinct content\n");

        RetrievalResult result = retrievalService.retrieve("needle", 10);

        assertThat(result.chunks())
                .extracting(RetrievedChunk::path)
                .containsExactly("src/A.java", "src/C.java");
    }

    @Test
    void suppressesChunksWithInvalidMetadata() {
        DocumentEntity invalidDocument = documentRepository.save(new DocumentEntity(
                "manual",
                " ",
                "src/Invalid.java",
                "invalid-hash"
        ));
        saveChunk(invalidDocument, 0, "needle invalid metadata\n");
        indexingService.index("src/Valid.java", "needle valid metadata\n");

        RetrievalResult result = retrievalService.retrieve("needle", 10);

        assertThat(result.chunks())
                .extracting(RetrievedChunk::path)
                .containsExactly("src/Valid.java");
    }

    @Test
    void changedDocumentReindexExcludesDeletedOldChunks() {
        indexingService.index("src/Reindexed.java", "needle old content\n");
        assertThat(retrievalService.retrieve("needle", 10).resultsCount()).isEqualTo(1);

        indexingService.index("src/Reindexed.java", "new content without the query\n");

        RetrievalResult result = retrievalService.retrieve("needle", 10);

        assertThat(result.resultsCount()).isZero();
        assertThat(result.chunks()).isEmpty();
    }

    @Test
    void preventsConsecutiveChunksFromSameFileFromDominatingResults() {
        DocumentEntity document = documentRepository.save(new DocumentEntity("aaa/Dense.java", "dense-hash"));
        saveChunk(document, 0, "needle alpha\n");
        saveChunk(document, 1, "needle beta\n");
        saveChunk(document, 2, "needle gamma\n");
        saveChunk(document, 3, "needle delta\n");
        indexingService.index("zzz/Other.java", "needle other\n");

        RetrievalResult result = retrievalService.retrieve("needle", 5);

        assertThat(result.chunks())
                .extracting(RetrievedChunk::path)
                .containsExactly("aaa/Dense.java", "aaa/Dense.java", "zzz/Other.java");
        assertThat(result.chunks().stream()
                .filter(chunk -> chunk.path().equals("aaa/Dense.java"))
                .count()).isEqualTo(2);
    }

    @Test
    void normalizesRetrievedContentAndPathFormatting() {
        DocumentEntity document = documentRepository.save(new DocumentEntity("manual", "all", "./src\\Main.java", "path-hash"));
        saveChunk(document, 0, "  needle\r\ncontent  \r\n");

        RetrievalResult result = retrievalService.retrieve("needle", 5);

        RetrievedChunk chunk = result.chunks().getFirst();
        assertThat(chunk.path()).isEqualTo("src/Main.java");
        assertThat(chunk.content()).isEqualTo("  needle\ncontent");
        assertThat(chunk.charCount()).isEqualTo("  needle\ncontent".length());
    }

    @Test
    void validatesQueryAndLimit() {
        assertThatThrownBy(() -> retrievalService.retrieve(" ", 5))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("query must not be blank");

        assertThatThrownBy(() -> retrievalService.retrieve("needle", 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("limit must be between 1 and 50");

        assertThatThrownBy(() -> retrievalService.retrieve("needle", 51))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("limit must be between 1 and 50");

        assertThatThrownBy(() -> retrievalService.retrieve("needle", 5, "unknown"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("mode must be keyword, semantic, or hybrid");
    }

    private void saveChunk(DocumentEntity document, int chunkIndex, String content) {
        chunkRepository.save(new ChunkEntity(
                document,
                chunkIndex,
                content,
                chunkIndex + 1,
                chunkIndex + 1,
                content.length()
        ));
    }
}
