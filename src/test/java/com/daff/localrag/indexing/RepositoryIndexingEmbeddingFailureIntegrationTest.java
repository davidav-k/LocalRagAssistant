package com.daff.localrag.indexing;

import com.daff.localrag.embedding.EmbeddingClient;
import com.daff.localrag.embedding.EmbeddingException;
import com.daff.localrag.scanner.ScanProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = "app.embedding.enabled=true")
class RepositoryIndexingEmbeddingFailureIntegrationTest {

    @TempDir
    Path tempDir;

    @Autowired
    private RepositoryIndexingService repositoryIndexingService;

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
    void embeddingFailureSkipsFileAndLeavesRepositoryIndexRecoverable() throws Exception {
        Path repo = tempDir.resolve("repo");
        Path sourceFile = repo.resolve("src/main/java/App.java");
        Files.createDirectories(sourceFile.getParent());
        Files.writeString(sourceFile, "class App { String value = \"embedding\"; }\n");
        when(embeddingClient.embed(anyString())).thenThrow(new EmbeddingException("Failed to generate embedding with Ollama"));

        RepositoryIndexingSummary failedResult = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(failedResult.scannedFiles()).isEqualTo(1);
        assertThat(failedResult.indexedFiles()).isZero();
        assertThat(failedResult.skippedFiles()).isEqualTo(1);
        assertThat(documentRepository.count()).isZero();
        assertThat(chunkRepository.count()).isZero();

        reset(embeddingClient, chunkEmbeddingWriter);
        when(embeddingClient.embed(anyString())).thenReturn(java.util.List.of(0.1));

        RepositoryIndexingSummary recoveredResult = repositoryIndexingService.indexRepository(repo, ScanProfile.BACKEND);

        assertThat(recoveredResult.scannedFiles()).isEqualTo(1);
        assertThat(recoveredResult.indexedFiles()).isEqualTo(1);
        assertThat(recoveredResult.skippedFiles()).isZero();
        assertThat(documentRepository.count()).isEqualTo(1);
        assertThat(chunkRepository.count()).isGreaterThan(0);
    }
}
