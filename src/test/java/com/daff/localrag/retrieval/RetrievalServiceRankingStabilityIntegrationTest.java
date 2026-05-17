package com.daff.localrag.retrieval;

import com.daff.localrag.embedding.EmbeddingClient;
import com.daff.localrag.indexing.ChunkEntity;
import com.daff.localrag.indexing.ChunkRepository;
import com.daff.localrag.indexing.DocumentEntity;
import com.daff.localrag.indexing.DocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
        "app.embedding.enabled=true",
        "app.embedding.dimensions=3",
        "app.retrieval.max-chunks-per-file=10",
        "app.retrieval.max-consecutive-chunks-per-file=10"
})
class RetrievalServiceRankingStabilityIntegrationTest {

    @Autowired
    private RetrievalService retrievalService;

    @Autowired
    private ChunkRepository chunkRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @MockitoBean
    private EmbeddingClient embeddingClient;

    @MockitoBean
    private SemanticChunkSearch semanticChunkSearch;

    @BeforeEach
    void setUp() {
        chunkRepository.deleteAll();
        documentRepository.deleteAll();
        reset(embeddingClient, semanticChunkSearch);
    }

    @Test
    void keywordRetrievalRanksOccurrencesThenPathThenChunkIndexDeterministically() {
        saveChunk("src/B.java", 1, "needle b later", 20, 20);
        saveChunk("src/A.java", 1, "needle a later", 20, 20);
        saveChunk("src/A.java", 0, "needle a first", 10, 10);
        saveChunk("src/Top.java", 0, "needle needle exact", 1, 1);

        RetrievalResult first = retrievalService.retrieve("needle", 10, RetrievalMode.KEYWORD);
        RetrievalResult second = retrievalService.retrieve("needle", 10, RetrievalMode.KEYWORD);

        assertThat(second.chunks()).containsExactlyElementsOf(first.chunks());
        assertThat(first.chunks())
                .extracting(RetrievedChunk::path, RetrievedChunk::chunkIndex, RetrievedChunk::score)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("src/Top.java", 0, 1.0),
                        org.assertj.core.groups.Tuple.tuple("src/A.java", 0, 0.5),
                        org.assertj.core.groups.Tuple.tuple("src/A.java", 1, 0.5),
                        org.assertj.core.groups.Tuple.tuple("src/B.java", 1, 0.5)
                );
    }

    @Test
    void keywordRetrievalIsolatesRepositoryAndProfileWithoutLeaks() {
        saveChunk("/repos/app", "backend", "src/Main.java", 0, "needle backend implementation", 1, 1);
        saveChunk("/repos/app", "docs", "README.md", 0, "needle docs usage", 1, 1);
        saveChunk("/repos/other", "backend", "src/Main.java", 0, "needle other repo", 1, 1);

        RetrievalResult result = retrievalService.retrieve(
                "needle",
                10,
                RetrievalMode.KEYWORD,
                "/repos/app",
                "backend"
        );

        assertThat(result.chunks())
                .extracting(RetrievedChunk::repositoryRoot, RetrievedChunk::profile, RetrievedChunk::path)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("/repos/app", "backend", "src/Main.java"));
    }

    @Test
    void semanticRetrievalUsesMockedVectorsAndStableTieBreakers() {
        List<Double> queryEmbedding = List.of(0.25, 0.5, 0.75);
        when(embeddingClient.embed("semantic query")).thenReturn(queryEmbedding);
        when(semanticChunkSearch.search(queryEmbedding, 25)).thenReturn(List.of(
                semanticMatch("00000000-0000-0000-0000-000000000003", "src/B.java", 0, "b semantic", 0.0),
                semanticMatch("00000000-0000-0000-0000-000000000002", "src/A.java", 1, "a one semantic", 0.0),
                semanticMatch("00000000-0000-0000-0000-000000000001", "src/A.java", 0, "a zero semantic", 0.0),
                semanticMatch("00000000-0000-0000-0000-000000000004", "src/C.java", 0, "far semantic", 1.0)
        ));

        RetrievalResult first = retrievalService.retrieve(" semantic query ", 5, RetrievalMode.SEMANTIC);
        RetrievalResult second = retrievalService.retrieve("semantic query", 5, RetrievalMode.SEMANTIC);

        assertThat(second.chunks()).containsExactlyElementsOf(first.chunks());
        assertThat(first.chunks())
                .extracting(RetrievedChunk::path, RetrievedChunk::chunkIndex, RetrievedChunk::score)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("src/A.java", 0, 1.0),
                        org.assertj.core.groups.Tuple.tuple("src/A.java", 1, 1.0),
                        org.assertj.core.groups.Tuple.tuple("src/B.java", 0, 1.0),
                        org.assertj.core.groups.Tuple.tuple("src/C.java", 0, 0.5)
                );
        verify(embeddingClient, org.mockito.Mockito.times(2)).embed("semantic query");
    }

    @Test
    void hybridRetrievalMergesSameChunkFromKeywordAndSemanticBranchesOnce() {
        saveChunk("src/Merged.java", 0, "needle needle merged", 1, 1);
        saveChunk("src/KeywordOnly.java", 0, "needle only", 1, 1);
        List<Double> queryEmbedding = List.of(1.0, 0.0, 0.0);
        when(embeddingClient.embed("needle")).thenReturn(queryEmbedding);
        when(semanticChunkSearch.search(queryEmbedding, 10)).thenReturn(List.of(
                semanticMatch("src/Merged.java", 0, "semantic branch duplicate", 0.0),
                semanticMatch("docs/SemanticOnly.md", 0, "semantic only", 0.0)
        ));

        RetrievalResult first = retrievalService.retrieve("needle", 2, RetrievalMode.HYBRID);
        RetrievalResult second = retrievalService.retrieve("needle", 2, RetrievalMode.HYBRID);

        assertThat(second.chunks()).containsExactlyElementsOf(first.chunks());
        assertThat(first.resultsCount()).isEqualTo(2);
        assertThat(first.chunks())
                .extracting(RetrievedChunk::path)
                .containsExactly("src/Merged.java", "docs/SemanticOnly.md");
        RetrievedChunk merged = first.chunks().getFirst();
        assertThat(merged.keywordScore()).isEqualTo(1.0);
        assertThat(merged.semanticScore()).isEqualTo(1.0);
        assertThat(merged.score()).isEqualTo(1.0);
    }

    @Test
    void retrievalSuppressesDuplicateContentWhileKeepingNeighboringChunks() {
        saveChunk("src/A.java", 0, "needle duplicate shared", 1, 1);
        saveChunk("src/B.java", 0, "needle duplicate shared", 1, 1);
        saveChunk("src/A.java", 1, "needle neighboring content", 2, 2);

        RetrievalResult result = retrievalService.retrieve("needle", 10, RetrievalMode.KEYWORD);

        assertThat(result.chunks())
                .extracting(RetrievedChunk::path, RetrievedChunk::chunkIndex, RetrievedChunk::content)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("src/A.java", 0, "needle duplicate shared"),
                        org.assertj.core.groups.Tuple.tuple("src/A.java", 1, "needle neighboring content")
                );
    }

    @Test
    void semanticScoreNormalizationDoesNotExposeNanOrNullScores() {
        List<Double> queryEmbedding = List.of(0.0, 1.0, 0.0);
        when(embeddingClient.embed("scores")).thenReturn(queryEmbedding);
        when(semanticChunkSearch.search(queryEmbedding, 15)).thenReturn(List.of(
                semanticMatch("00000000-0000-0000-0000-000000000011", "src/Finite.java", 0, "finite distance content", 0.0),
                semanticMatch("00000000-0000-0000-0000-000000000012", "src/Infinite.java", 0, "unbounded distance content", Double.POSITIVE_INFINITY),
                semanticMatch("00000000-0000-0000-0000-000000000013", "src/Nan.java", 0, "not a number distance content", Double.NaN)
        ));

        RetrievalResult result = retrievalService.retrieve("scores", 3, RetrievalMode.SEMANTIC);

        assertThat(result.chunks()).hasSize(3);
        assertThat(result.chunks())
                .allSatisfy(chunk -> {
                    assertThat(Double.isFinite(chunk.score())).isTrue();
                    assertThat(Double.isFinite(chunk.keywordScore())).isTrue();
                    assertThat(Double.isFinite(chunk.semanticScore())).isTrue();
                });
        assertThat(result.chunks())
                .extracting(RetrievedChunk::path, RetrievedChunk::score)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("src/Finite.java", 1.0),
                        org.assertj.core.groups.Tuple.tuple("src/Infinite.java", 0.0),
                        org.assertj.core.groups.Tuple.tuple("src/Nan.java", 0.0)
                );
    }

    @Test
    void emptyHybridRetrievalIsStableAndRespectsLimit() {
        List<Double> queryEmbedding = List.of(0.0, 0.0, 1.0);
        when(embeddingClient.embed("missing")).thenReturn(queryEmbedding);
        when(semanticChunkSearch.search(queryEmbedding, 20)).thenReturn(List.of());

        RetrievalResult first = retrievalService.retrieve("missing", 4, RetrievalMode.HYBRID);
        RetrievalResult second = retrievalService.retrieve("missing", 4, RetrievalMode.HYBRID);

        assertThat(first.resultsCount()).isZero();
        assertThat(first.chunks()).isEmpty();
        assertThat(second.chunks()).containsExactlyElementsOf(first.chunks());
    }

    private void saveChunk(String path, int chunkIndex, String content, int startLine, int endLine) {
        DocumentEntity document = documentRepository
                .findByRepositoryRootAndProfileAndPath("manual", "all", path)
                .orElseGet(() -> documentRepository.save(new DocumentEntity(path, path + "-hash")));
        chunkRepository.save(new ChunkEntity(
                document,
                chunkIndex,
                content,
                startLine,
                endLine,
                content.length()
        ));
    }

    private void saveChunk(
            String repositoryRoot,
            String profile,
            String path,
            int chunkIndex,
            String content,
            int startLine,
            int endLine
    ) {
        DocumentEntity document = documentRepository
                .findByRepositoryRootAndProfileAndPath(repositoryRoot, profile, path)
                .orElseGet(() -> documentRepository.save(new DocumentEntity(
                        repositoryRoot,
                        profile,
                        path,
                        repositoryRoot + "-" + profile + "-" + path + "-hash"
                )));
        chunkRepository.save(new ChunkEntity(
                document,
                chunkIndex,
                content,
                startLine,
                endLine,
                content.length()
        ));
    }

    private SemanticChunkSearch.SemanticChunkMatch semanticMatch(
            String path,
            int chunkIndex,
            String content,
            double distance
    ) {
        return new SemanticChunkSearch.SemanticChunkMatch(path, chunkIndex, content, 1, 1, content.length(), distance);
    }

    private SemanticChunkSearch.SemanticChunkMatch semanticMatch(
            String chunkId,
            String path,
            int chunkIndex,
            String content,
            double distance
    ) {
        return new SemanticChunkSearch.SemanticChunkMatch(
                "manual",
                "all",
                path,
                chunkIndex,
                content,
                chunkIndex + 1,
                chunkIndex + 1,
                content.length(),
                UUID.fromString(chunkId),
                distance
        );
    }
}
