package com.daff.localrag.contextpack;

import com.daff.localrag.indexing.ChunkRepository;
import com.daff.localrag.indexing.DocumentRepository;
import com.daff.localrag.indexing.IndexingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "app.context-pack.max-estimated-tokens=80")
class ContextPackServiceTruncationIntegrationTest {

    @Autowired
    private ContextPackService contextPackService;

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
    void truncatesByDroppingWholeChunksWithoutBreakingMarkdown() {
        indexingService.index("src/A.java", "needle a\n");
        indexingService.index("src/B.java", "needle b\n");
        indexingService.index("src/C.java", "needle c\n");

        ContextPackResult result = contextPackService.generate("needle", 10);

        assertThat(result.truncated()).isTrue();
        assertThat(result.includedChunkCount()).isEqualTo(2);
        assertThat(result.estimatedTokenCount()).isLessThanOrEqualTo(80);
        assertThat(result.chunks())
                .extracting(ContextPackChunk::path)
                .containsExactly("src/A.java", "src/B.java");
        assertThat(result.markdown())
                .contains("Truncated: `true`")
                .contains("## File: `src/A.java`")
                .contains("## File: `src/B.java`")
                .doesNotContain("## File: `src/C.java`");
        assertThat(countOccurrences(result.markdown(), "```")).isEven();
    }

    private int countOccurrences(String value, String needle) {
        int count = 0;
        int from = 0;
        while (from < value.length()) {
            int index = value.indexOf(needle, from);
            if (index < 0) {
                return count;
            }
            count++;
            from = index + needle.length();
        }
        return count;
    }
}
