package com.daff.localrag.indexing;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "app.indexing.max-chunks-per-file=1")
class IndexingServiceLimitIntegrationTest {

    @Autowired
    private IndexingService indexingService;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private ChunkRepository chunkRepository;

    @BeforeEach
    void setUp() {
        chunkRepository.deleteAll();
        documentRepository.deleteAll();
    }

    @Test
    void skipsNewFileWhenChunkCountExceedsConfiguredLimit() {
        IndexingResult result = indexingService.index(
                "/repos/limits",
                "backend",
                "src/Large.java",
                repeatedLines("class Large { void run() { System.out.println(\"needle\"); } }", 220),
                Instant.parse("2026-05-08T00:00:00Z")
        );

        assertThat(result.indexed()).isFalse();
        assertThat(result.skipped()).isTrue();
        assertThat(result.unchanged()).isFalse();
        assertThat(result.chunksStored()).isZero();
        assertThat(documentRepository.findByRepositoryRootAndProfileAndPath(
                "/repos/limits",
                "backend",
                "src/Large.java"
        )).isEmpty();
        assertThat(chunkRepository.count()).isZero();
    }

    @Test
    void preservesExistingIndexAndMarksSeenWhenChangedFileExceedsChunkLimit() {
        Instant firstSeenAt = Instant.parse("2026-05-08T00:00:00Z");
        Instant secondSeenAt = Instant.parse("2026-05-08T00:05:00Z");
        indexingService.index(
                "/repos/limits",
                "backend",
                "src/Existing.java",
                "class Existing {}\n",
                firstSeenAt
        );
        DocumentEntity originalDocument = documentRepository.findByRepositoryRootAndProfileAndPath(
                "/repos/limits",
                "backend",
                "src/Existing.java"
        ).orElseThrow();
        String originalHash = originalDocument.getContentHash();
        long originalChunkCount = chunkRepository.countByDocument(originalDocument);

        IndexingResult skippedResult = indexingService.index(
                "/repos/limits",
                "backend",
                "src/Existing.java",
                repeatedLines("class Existing { void changed() { System.out.println(\"needle\"); } }", 220),
                secondSeenAt
        );

        DocumentEntity preservedDocument = documentRepository.findByRepositoryRootAndProfileAndPath(
                "/repos/limits",
                "backend",
                "src/Existing.java"
        ).orElseThrow();
        assertThat(skippedResult.skipped()).isTrue();
        assertThat(skippedResult.unchanged()).isFalse();
        assertThat(preservedDocument.getContentHash()).isEqualTo(originalHash);
        assertThat(preservedDocument.getLastSeenAt()).isEqualTo(secondSeenAt);
        assertThat(chunkRepository.countByDocument(preservedDocument)).isEqualTo(originalChunkCount);
    }

    private String repeatedLines(String line, int count) {
        return IntStream.range(0, count)
                .mapToObj(index -> line)
                .collect(Collectors.joining("\n"));
    }
}
