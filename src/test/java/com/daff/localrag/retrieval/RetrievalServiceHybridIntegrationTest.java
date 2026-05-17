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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {
        "app.embedding.enabled=true",
        "app.embedding.dimensions=3"
})
class RetrievalServiceHybridIntegrationTest {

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
    void hybridRetrievalMergesCandidatesOrdersDeterministicallyAndRespectsLimit() {
        saveChunk("src/Duplicate.java", 0, "needle needle\n", 1, 1);
        saveChunk("src/KeywordOnly.java", 0, "needle\n", 1, 1);
        saveChunk("src/ExtraKeyword.java", 0, "needle\n", 1, 1);

        List<Double> queryEmbedding = List.of(1.0, 0.0, 0.0);
        when(embeddingClient.embed("needle")).thenReturn(queryEmbedding);
        when(semanticChunkSearch.search(queryEmbedding, 20)).thenReturn(List.of(
                semanticMatch("src/Duplicate.java", 0, "semantic duplicate", 0.25),
                semanticMatch("docs/B.md", 0, "semantic only b", 0.1),
                semanticMatch("docs/A.md", 0, "semantic only a", 0.1)
        ));

        RetrievalResult result = retrievalService.retrieve(" needle ", 4, RetrievalMode.HYBRID);

        assertThat(result.query()).isEqualTo("needle");
        assertThat(result.limit()).isEqualTo(4);
        assertThat(result.mode()).isEqualTo(RetrievalMode.HYBRID);
        assertThat(result.resultsCount()).isEqualTo(4);
        assertThat(result.chunks())
                .extracting(RetrievedChunk::path)
                .containsExactly(
                        "src/Duplicate.java",
                        "docs/A.md",
                        "docs/B.md",
                        "src/ExtraKeyword.java"
                );

        RetrievedChunk duplicate = result.chunks().getFirst();
        assertThat(duplicate.score()).isEqualTo(0.928);
        assertThat(duplicate.keywordScore()).isEqualTo(1.0);
        assertThat(duplicate.semanticScore()).isEqualTo(0.88);

        RetrievedChunk semanticOnly = result.chunks().get(1);
        assertThat(semanticOnly.keywordScore()).isZero();
        assertThat(semanticOnly.semanticScore()).isEqualTo(1.0);

        RetrievedChunk keywordOnly = result.chunks().get(3);
        assertThat(keywordOnly.keywordScore()).isEqualTo(0.5);
        assertThat(keywordOnly.semanticScore()).isZero();

        verify(embeddingClient).embed("needle");
        verify(semanticChunkSearch).search(queryEmbedding, 20);
    }

    @Test
    void hybridRetrievalScopesKeywordAndSemanticCandidatesConsistently() {
        saveChunk("/repos/one", "backend", "src/Main.java", 0, "needle from one\n", 1, 1);
        saveChunk("/repos/two", "backend", "src/Main.java", 0, "needle from two\n", 1, 1);

        List<Double> queryEmbedding = List.of(1.0, 0.0, 0.0);
        when(embeddingClient.embed("needle")).thenReturn(queryEmbedding);
        when(semanticChunkSearch.search(queryEmbedding, 10, "/repos/two", "backend")).thenReturn(List.of(
                semanticMatch("/repos/two", "backend", "src/Main.java", 0, "semantic from two", 0.2)
        ));

        RetrievalResult result = retrievalService.retrieve("needle", 2, RetrievalMode.HYBRID, "/repos/two", "backend");

        assertThat(result.chunks()).isNotEmpty();
        assertThat(result.chunks())
                .allSatisfy(chunk -> {
                    assertThat(chunk.repositoryRoot()).isEqualTo("/repos/two");
                    assertThat(chunk.profile()).isEqualTo("backend");
                });
        verify(semanticChunkSearch).search(queryEmbedding, 10, "/repos/two", "backend");
        verify(semanticChunkSearch, never()).search(queryEmbedding, 10);
    }

    private void saveChunk(String path, int chunkIndex, String content, int startLine, int endLine) {
        DocumentEntity document = documentRepository.save(new DocumentEntity(path, path + "-hash"));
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
        DocumentEntity document = documentRepository.save(new DocumentEntity(
                repositoryRoot,
                profile,
                path,
                repositoryRoot + "-" + profile + "-" + path + "-hash"
        ));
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
        return new SemanticChunkSearch.SemanticChunkMatch(
                path,
                chunkIndex,
                content,
                1,
                1,
                content.length(),
                distance
        );
    }

    private SemanticChunkSearch.SemanticChunkMatch semanticMatch(
            String repositoryRoot,
            String profile,
            String path,
            int chunkIndex,
            String content,
            double distance
    ) {
        return new SemanticChunkSearch.SemanticChunkMatch(
                repositoryRoot,
                profile,
                path,
                chunkIndex,
                content,
                1,
                1,
                content.length(),
                distance
        );
    }
}
