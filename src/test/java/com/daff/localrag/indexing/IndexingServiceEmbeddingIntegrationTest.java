package com.daff.localrag.indexing;

import com.daff.localrag.embedding.EmbeddingClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "app.embedding.enabled=true")
class IndexingServiceEmbeddingIntegrationTest {

    @Autowired
    private IndexingService indexingService;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private ChunkRepository chunkRepository;

    @MockitoBean
    private EmbeddingClient embeddingClient;

    @MockitoBean
    private ChunkEmbeddingWriter chunkEmbeddingWriter;

    @BeforeEach
    void setUp() {
        chunkRepository.deleteAll();
        documentRepository.deleteAll();
        reset(embeddingClient, chunkEmbeddingWriter);
    }

    @Test
    void generatesAndStoresEmbeddingForEachChunkWhenEnabled() {
        when(embeddingClient.embed(anyString())).thenReturn(List.of(0.1, 0.2, 0.3));
        String path = "src/EmbeddingEnabled.java";
        String content = repeatedLines("class EmbeddingEnabled { void run() {} }", 180);

        IndexingResult result = indexingService.index(path, content);
        DocumentEntity document = documentRepository.findByRepositoryRootAndProfileAndPath("manual", "all", path)
                .orElseThrow();
        List<ChunkEntity> chunks = chunkRepository.findByDocumentOrderByChunkIndex(document);

        assertThat(result.indexed()).isTrue();
        assertThat(result.chunksStored()).isEqualTo(chunks.size());
        assertThat(result.embeddingsStored()).isEqualTo(chunks.size());
        assertThat(chunks).isNotEmpty();

        ArgumentCaptor<String> embeddedText = ArgumentCaptor.forClass(String.class);
        verify(embeddingClient, times(chunks.size())).embed(embeddedText.capture());
        verify(chunkEmbeddingWriter).writeEmbeddings(
                eq(chunks.stream().map(ChunkEntity::getId).toList()),
                eq(chunks.stream().map(ignored -> List.of(0.1, 0.2, 0.3)).toList())
        );
        assertThat(embeddedText.getAllValues())
                .containsExactlyElementsOf(chunks.stream()
                        .map(ChunkEntity::getContent)
                        .toList());
    }

    @Test
    void unchangedScopedFileUpdatesLastSeenWithoutRegeneratingEmbeddings() {
        when(embeddingClient.embed(anyString())).thenReturn(List.of(0.1, 0.2, 0.3));
        String path = "src/EmbeddingUnchanged.java";
        String content = repeatedLines("class EmbeddingUnchanged { void run() {} }", 180);

        indexingService.index("/repos/one", "backend", path, content);
        reset(embeddingClient, chunkEmbeddingWriter);

        IndexingResult result = indexingService.index("/repos/one", "backend", path, content);

        assertThat(result.skipped()).isFalse();
        assertThat(result.unchanged()).isTrue();
        verifyNoInteractions(embeddingClient, chunkEmbeddingWriter);
    }

    @Test
    void changedFileRegeneratesEmbeddingsOnlyForReplacementChunks() {
        when(embeddingClient.embed(anyString())).thenReturn(List.of(0.1, 0.2, 0.3));
        String path = "src/EmbeddingChanged.java";
        String originalContent = repeatedLines("class EmbeddingChanged { void run() {} }", 180);
        String changedContent = repeatedLines("class EmbeddingChanged { void changed() {} }", 40);

        indexingService.index(path, originalContent);
        reset(embeddingClient, chunkEmbeddingWriter);
        when(embeddingClient.embed(anyString())).thenReturn(List.of(0.4, 0.5, 0.6));

        IndexingResult result = indexingService.index(path, changedContent);
        DocumentEntity document = documentRepository.findByRepositoryRootAndProfileAndPath("manual", "all", path)
                .orElseThrow();
        List<ChunkEntity> replacementChunks = chunkRepository.findByDocumentOrderByChunkIndex(document);

        assertThat(result.updated()).isTrue();
        assertThat(result.chunksStored()).isEqualTo(replacementChunks.size());
        assertThat(result.embeddingsStored()).isEqualTo(replacementChunks.size());
        verify(embeddingClient, times(replacementChunks.size())).embed(anyString());
        verify(chunkEmbeddingWriter).writeEmbeddings(
                eq(replacementChunks.stream().map(ChunkEntity::getId).toList()),
                eq(replacementChunks.stream().map(ignored -> List.of(0.4, 0.5, 0.6)).toList())
        );
    }

    @Test
    void embeddingFailureRollsBackChangedDocumentState() {
        String path = "src/EmbeddingRollback.java";
        when(embeddingClient.embed(anyString())).thenReturn(List.of(0.1));
        indexingService.index(path, repeatedLines("class EmbeddingRollback { void run() {} }", 180));

        DocumentEntity originalDocument = documentRepository.findByRepositoryRootAndProfileAndPath("manual", "all", path)
                .orElseThrow();
        String originalHash = originalDocument.getContentHash();
        List<String> originalChunkContents = chunkRepository.findByDocumentOrderByChunkIndex(originalDocument).stream()
                .map(ChunkEntity::getContent)
                .toList();

        reset(embeddingClient, chunkEmbeddingWriter);
        doThrow(new RuntimeException("forced embedding failure"))
                .when(embeddingClient)
                .embed(anyString());

        assertThatThrownBy(() -> indexingService.index(
                path,
                repeatedLines("class EmbeddingRollback { void changed() {} }", 40)
        ))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("forced embedding failure");

        DocumentEntity documentAfterRollback = documentRepository
                .findByRepositoryRootAndProfileAndPath("manual", "all", path)
                .orElseThrow();
        List<String> chunksAfterRollback = chunkRepository.findByDocumentOrderByChunkIndex(documentAfterRollback).stream()
                .map(ChunkEntity::getContent)
                .toList();

        assertThat(documentAfterRollback.getContentHash()).isEqualTo(originalHash);
        assertThat(chunksAfterRollback).containsExactlyElementsOf(originalChunkContents);
    }

    @Test
    void embeddingWriterFailureRollsBackChangedDocumentState() {
        String path = "src/EmbeddingWriterRollback.java";
        when(embeddingClient.embed(anyString())).thenReturn(List.of(0.1));
        indexingService.index(path, repeatedLines("class EmbeddingWriterRollback { void run() {} }", 180));

        DocumentEntity originalDocument = documentRepository.findByRepositoryRootAndProfileAndPath("manual", "all", path)
                .orElseThrow();
        String originalHash = originalDocument.getContentHash();
        List<String> originalChunkContents = chunkRepository.findByDocumentOrderByChunkIndex(originalDocument).stream()
                .map(ChunkEntity::getContent)
                .toList();

        reset(embeddingClient, chunkEmbeddingWriter);
        when(embeddingClient.embed(anyString())).thenReturn(List.of(0.2));
        doThrow(new RuntimeException("forced embedding writer failure"))
                .when(chunkEmbeddingWriter)
                .writeEmbeddings(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.anyList());

        assertThatThrownBy(() -> indexingService.index(
                path,
                repeatedLines("class EmbeddingWriterRollback { void changed() {} }", 40)
        ))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("forced embedding writer failure");

        DocumentEntity documentAfterRollback = documentRepository
                .findByRepositoryRootAndProfileAndPath("manual", "all", path)
                .orElseThrow();
        List<String> chunksAfterRollback = chunkRepository.findByDocumentOrderByChunkIndex(documentAfterRollback).stream()
                .map(ChunkEntity::getContent)
                .toList();

        assertThat(documentAfterRollback.getContentHash()).isEqualTo(originalHash);
        assertThat(chunksAfterRollback).containsExactlyElementsOf(originalChunkContents);
    }

    private String repeatedLines(String line, int count) {
        return IntStream.range(0, count)
                .mapToObj(index -> line)
                .collect(Collectors.joining("\n"));
    }
}
