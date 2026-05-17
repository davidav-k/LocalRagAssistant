package com.daff.localrag.retrieval;

import com.daff.localrag.indexing.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "app.retrieval.candidate-multiplier=2147483647",
        "app.retrieval.max-consecutive-chunks-per-file=1"
})
class RetrievalServiceStabilizationIntegrationTest {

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
    void skippedCandidateDoesNotReserveDuplicateContent() {
        DocumentEntity denseDocument = documentRepository.save(new DocumentEntity("aaa/Dense.java", "dense-hash"));
        saveChunk(denseDocument, 0, "needle accepted first\n");
        saveChunk(denseDocument, 1, "needle shared later\n");
        indexingService.index("bbb/Other.java", "needle shared later\n");

        RetrievalResult result = retrievalService.retrieve("needle", 5);

        assertThat(result.chunks())
                .extracting(RetrievedChunk::path, RetrievedChunk::content)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("aaa/Dense.java", "needle accepted first"),
                        org.assertj.core.groups.Tuple.tuple("bbb/Other.java", "needle shared later")
                );
    }

    @Test
    void clampsCandidateLimitWhenMultiplierIsMisconfiguredTooHigh() {
        indexingService.index("src/Main.java", "needle content\n");

        RetrievalResult result = retrievalService.retrieve("needle", 50);

        assertThat(result.resultsCount()).isEqualTo(1);
        assertThat(result.chunks().getFirst().path()).isEqualTo("src/Main.java");
    }

    @Test
    void preservesLeadingIndentationInRetrievedChunkContent() {
        DocumentEntity document = documentRepository.save(new DocumentEntity("src/Indented.java", "indented-hash"));
        saveChunk(document, 0, "    void needle() {\n        call();\n    }\n\n");

        RetrievalResult result = retrievalService.retrieve("needle", 5);

        assertThat(result.chunks())
                .extracting(RetrievedChunk::content)
                .containsExactly("    void needle() {\n        call();\n    }");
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
