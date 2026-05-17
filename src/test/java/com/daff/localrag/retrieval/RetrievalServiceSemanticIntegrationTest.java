package com.daff.localrag.retrieval;

import com.daff.localrag.embedding.EmbeddingClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {
        "app.embedding.enabled=true",
        "app.embedding.dimensions=3"
})
class RetrievalServiceSemanticIntegrationTest {

    @Autowired
    private RetrievalService retrievalService;

    @MockitoBean
    private EmbeddingClient embeddingClient;

    @MockitoBean
    private SemanticChunkSearch semanticChunkSearch;

    @BeforeEach
    void setUp() {
        reset(embeddingClient, semanticChunkSearch);
    }

    @Test
    void semanticRetrievalEmbedsQueryAndMapsNearestChunks() {
        List<Double> queryEmbedding = List.of(1.0, 0.0, 0.0);
        when(embeddingClient.embed("repository indexing flow")).thenReturn(queryEmbedding);
        when(semanticChunkSearch.search(queryEmbedding, 10)).thenReturn(List.of(
                new SemanticChunkSearch.SemanticChunkMatch(
                        "src/Closest.java",
                        0,
                        "closest content",
                        1,
                        3,
                        15,
                        0.1
                ),
                new SemanticChunkSearch.SemanticChunkMatch(
                        "src/Farther.java",
                        1,
                        "farther content",
                        5,
                        7,
                        14,
                        0.5
                )
        ));

        RetrievalResult result = retrievalService.retrieve(" repository indexing flow ", 2, "semantic");

        assertThat(result.query()).isEqualTo("repository indexing flow");
        assertThat(result.limit()).isEqualTo(2);
        assertThat(result.mode()).isEqualTo(RetrievalMode.SEMANTIC);
        assertThat(result.resultsCount()).isEqualTo(2);
        assertThat(result.chunks())
                .extracting(RetrievedChunk::path)
                .containsExactly("src/Closest.java", "src/Farther.java");
        assertThat(result.chunks().get(0).score()).isGreaterThan(result.chunks().get(1).score());
        assertThat(result.chunks().get(0).score()).isEqualTo(0.909091);

        verify(embeddingClient).embed("repository indexing flow");
        verify(semanticChunkSearch).search(queryEmbedding, 10);
    }

    @Test
    void semanticRetrievalReturnsEmptyResultWhenSearchFindsNoEmbeddedChunks() {
        List<Double> queryEmbedding = List.of(0.0, 1.0, 0.0);
        when(embeddingClient.embed("missing")).thenReturn(queryEmbedding);
        when(semanticChunkSearch.search(queryEmbedding, 25)).thenReturn(List.of());

        RetrievalResult result = retrievalService.retrieve("missing", 5, RetrievalMode.SEMANTIC);

        assertThat(result.mode()).isEqualTo(RetrievalMode.SEMANTIC);
        assertThat(result.resultsCount()).isZero();
        assertThat(result.chunks()).isEmpty();
    }

    @Test
    void semanticRetrievalFiltersBlankChunksAfterNormalization() {
        List<Double> queryEmbedding = List.of(0.0, 1.0, 0.0);
        when(embeddingClient.embed("needle")).thenReturn(queryEmbedding);
        when(semanticChunkSearch.search(queryEmbedding, 10)).thenReturn(List.of(
                new SemanticChunkSearch.SemanticChunkMatch(
                        "src/Blank.java",
                        0,
                        " \r\n\t ",
                        1,
                        1,
                        5,
                        0.01
                ),
                new SemanticChunkSearch.SemanticChunkMatch(
                        "src/Useful.java",
                        0,
                        "useful content",
                        1,
                        1,
                        14,
                        0.02
                )
        ));

        RetrievalResult result = retrievalService.retrieve("needle", 2, RetrievalMode.SEMANTIC);

        assertThat(result.resultsCount()).isEqualTo(1);
        assertThat(result.chunks())
                .extracting(RetrievedChunk::path)
                .containsExactly("src/Useful.java");
    }

    @Test
    void semanticRetrievalUsesScopedSearchWhenRepositoryScopeIsProvided() {
        List<Double> queryEmbedding = List.of(0.0, 0.0, 1.0);
        when(embeddingClient.embed("needle")).thenReturn(queryEmbedding);
        when(semanticChunkSearch.search(queryEmbedding, 15, "/repos/one", "backend")).thenReturn(List.of(
                new SemanticChunkSearch.SemanticChunkMatch(
                        "/repos/one",
                        "backend",
                        "src/Main.java",
                        0,
                        "scoped semantic content",
                        1,
                        1,
                        23,
                        0.2
                )
        ));

        RetrievalResult result = retrievalService.retrieve("needle", 3, RetrievalMode.SEMANTIC, "/repos/one", "backend");

        assertThat(result.resultsCount()).isEqualTo(1);
        assertThat(result.chunks().getFirst().repositoryRoot()).isEqualTo("/repos/one");
        assertThat(result.chunks().getFirst().profile()).isEqualTo("backend");
        verify(semanticChunkSearch).search(queryEmbedding, 15, "/repos/one", "backend");
        verify(semanticChunkSearch, never()).search(queryEmbedding, 15);
    }

    @Test
    void semanticRetrievalUsesPathChunkAndIdTieBreakersForEqualScores() {
        List<Double> queryEmbedding = List.of(1.0, 1.0, 0.0);
        when(embeddingClient.embed("tie")).thenReturn(queryEmbedding);
        when(semanticChunkSearch.search(queryEmbedding, 20)).thenReturn(List.of(
                semanticMatch(UUID.fromString("00000000-0000-0000-0000-000000000003"), "src/B.java", 0, "b content", 0.0),
                semanticMatch(UUID.fromString("00000000-0000-0000-0000-000000000002"), "src/A.java", 1, "a one content", 0.0),
                semanticMatch(UUID.fromString("00000000-0000-0000-0000-000000000001"), "src/A.java", 0, "a zero content", 0.0)
        ));

        RetrievalResult first = retrievalService.retrieve("tie", 4, RetrievalMode.SEMANTIC);
        RetrievalResult second = retrievalService.retrieve("tie", 4, RetrievalMode.SEMANTIC);

        assertThat(first.chunks())
                .extracting(RetrievedChunk::path, RetrievedChunk::chunkIndex, RetrievedChunk::score)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("src/A.java", 0, 1.0),
                        org.assertj.core.groups.Tuple.tuple("src/A.java", 1, 1.0),
                        org.assertj.core.groups.Tuple.tuple("src/B.java", 0, 1.0)
                );
        assertThat(second.chunks()).containsExactlyElementsOf(first.chunks());
    }

    @Test
    void semanticRetrievalSuppressesDuplicateChunkIdsAndFileChunkCollisions() {
        List<Double> queryEmbedding = List.of(0.0, 1.0, 1.0);
        UUID sharedChunkId = UUID.fromString("00000000-0000-0000-0000-000000000010");
        when(embeddingClient.embed("duplicates")).thenReturn(queryEmbedding);
        when(semanticChunkSearch.search(queryEmbedding, 25)).thenReturn(List.of(
                semanticMatch(sharedChunkId, "src/A.java", 0, "best id content", 0.1),
                semanticMatch(sharedChunkId, "src/B.java", 0, "duplicate id content", 0.2),
                semanticMatch(UUID.fromString("00000000-0000-0000-0000-000000000011"), "src/C.java", 0, "best file chunk", 0.3),
                semanticMatch(UUID.fromString("00000000-0000-0000-0000-000000000012"), "src/C.java", 0, "duplicate file chunk", 0.4)
        ));

        RetrievalResult result = retrievalService.retrieve("duplicates", 5, RetrievalMode.SEMANTIC);

        assertThat(result.chunks())
                .extracting(RetrievedChunk::path, RetrievedChunk::content)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("src/A.java", "best id content"),
                        org.assertj.core.groups.Tuple.tuple("src/C.java", "best file chunk")
                );
    }

    @Test
    void semanticRetrievalSuppressesInvalidCandidatesBeforeSorting() {
        List<Double> queryEmbedding = List.of(1.0, 0.0, 1.0);
        when(embeddingClient.embed("invalid")).thenReturn(queryEmbedding);
        when(semanticChunkSearch.search(queryEmbedding, 20)).thenReturn(List.of(
                new SemanticChunkSearch.SemanticChunkMatch(
                        null,
                        "all",
                        "src/NullRepository.java",
                        0,
                        "invalid repository",
                        1,
                        1,
                        18,
                        UUID.fromString("00000000-0000-0000-0000-000000000020"),
                        Double.NaN
                ),
                new SemanticChunkSearch.SemanticChunkMatch(
                        "manual",
                        "all",
                        null,
                        0,
                        "invalid path",
                        1,
                        1,
                        12,
                        UUID.fromString("00000000-0000-0000-0000-000000000021"),
                        0.1
                ),
                semanticMatch(
                        UUID.fromString("00000000-0000-0000-0000-000000000022"),
                        "src/Valid.java",
                        0,
                        "valid content",
                        0.2
                )
        ));

        RetrievalResult result = retrievalService.retrieve("invalid", 4, RetrievalMode.SEMANTIC);

        assertThat(result.chunks())
                .extracting(RetrievedChunk::path)
                .containsExactly("src/Valid.java");
    }

    private SemanticChunkSearch.SemanticChunkMatch semanticMatch(
            UUID chunkId,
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
                chunkId,
                distance
        );
    }
}
