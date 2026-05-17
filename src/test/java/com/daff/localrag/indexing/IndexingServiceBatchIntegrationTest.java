package com.daff.localrag.indexing;

import com.daff.localrag.embedding.EmbeddingClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {
        "app.indexing.batch-size=2",
        "app.indexing.flush-interval=1",
        "app.embedding.enabled=true"
})
class IndexingServiceBatchIntegrationTest {

    @Autowired
    private IndexingService indexingService;

    @Autowired
    private DocumentRepository documentRepository;

    @MockitoSpyBean
    private ChunkRepository chunkRepository;

    @MockitoBean
    private EmbeddingClient embeddingClient;

    @MockitoBean
    private ChunkEmbeddingWriter chunkEmbeddingWriter;

    @BeforeEach
    void setUp() {
        chunkRepository.deleteAll();
        documentRepository.deleteAll();
        reset(chunkRepository, embeddingClient, chunkEmbeddingWriter);
        when(embeddingClient.embed(anyString())).thenReturn(List.of(0.1, 0.2, 0.3));
    }

    @Test
    void storesChunksInConfiguredBatchesAndReportsBatchCount() {
        String content = repeatedLines("class Batched { void run() { System.out.println(\"batch\"); } }", 240);

        IndexingResult result = indexingService.index("/repos/batch", "backend", "src/Batched.java", content);

        assertThat(result.indexed()).isTrue();
        assertThat(result.chunksStored()).isGreaterThan(2);
        assertThat(result.embeddingsStored()).isEqualTo(result.chunksStored());
        assertThat(result.batchCount()).isEqualTo((result.chunksStored() + 1) / 2);
        verify(chunkRepository, times(result.batchCount())).saveAll(any());
        verify(chunkEmbeddingWriter, times(result.batchCount())).writeEmbeddings(any(), any());
    }

    @Test
    void laterBatchFailureRollsBackDocumentAndChunks() {
        AtomicInteger flushCalls = new AtomicInteger();
        doAnswer(invocation -> {
            if (flushCalls.incrementAndGet() == 2) {
                throw new RuntimeException("forced second batch failure");
            }
            return null;
        }).when(chunkRepository).flush();

        assertThatThrownBy(() -> indexingService.index(
                "/repos/batch-failure",
                "backend",
                "src/BrokenBatch.java",
                repeatedLines("class BrokenBatch { void run() { System.out.println(\"batch\"); } }", 240)
        ))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("forced second batch failure");

        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath(
                "/repos/batch-failure",
                "backend",
                "src/BrokenBatch.java"
        )).isEmpty();
        assertThat(chunkRepository.count()).isZero();
    }

    private String repeatedLines(String line, int count) {
        return IntStream.range(0, count)
                .mapToObj(index -> line)
                .collect(Collectors.joining("\n"));
    }
}
