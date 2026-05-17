package com.daff.localrag.contextpack;

import com.daff.localrag.indexing.ChunkRepository;
import com.daff.localrag.indexing.DocumentRepository;
import com.daff.localrag.indexing.IndexingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ContextPackServiceIntegrationTest {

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
    void generatesMarkdownContextPackForKeywordMatches() {
        indexingService.index("src/zeta/Low.java", "class Low {\n  void needle() {}\n}\n");
        indexingService.index("src/alpha/Low.java", "class Alpha {\n  void needle() {}\n}\n");
        indexingService.index("src/high/High.java", "needle Needle NEEDLE\n");
        indexingService.index("docs/NoMatch.md", "no matching keyword here\n");

        ContextPackResult result = contextPackService.generate("needle", 10);

        assertThat(result.query()).isEqualTo("needle");
        assertThat(result.limit()).isEqualTo(10);
        assertThat(result.mode().value()).isEqualTo("keyword");
        assertThat(result.chunksCount()).isEqualTo(3);
        assertThat(result.includedChunkCount()).isEqualTo(3);
        assertThat(result.estimatedTokenCount()).isPositive();
        assertThat(result.truncated()).isFalse();
        assertThat(result.chunks())
                .extracting(ContextPackChunk::path)
                .containsExactly(
                        "src/high/High.java",
                        "src/alpha/Low.java",
                        "src/zeta/Low.java"
                );
        assertThat(result.markdown())
                .contains("# Context Pack")
                .contains("Query: `needle`")
                .contains("Mode: `keyword`")
                .contains("Chunks: `3`")
                .contains("Tokens: `")
                .contains("Truncated: `false`")
                .contains("Files: `3`")
                .contains("## File: `src/high/High.java`")
                .contains("### Chunk 0 (lines 1-1)")
                .contains("```java\nneedle Needle NEEDLE\n```")
                .contains("## File: `src/alpha/Low.java`")
                .contains("class Alpha");
    }

    @Test
    void repeatedGenerationProducesIdenticalMarkdown() {
        indexingService.index("src/B.java", "needle beta\n");
        indexingService.index("src/A.java", "needle alpha\n");

        ContextPackResult first = contextPackService.generate("needle", 10);
        ContextPackResult second = contextPackService.generate("needle", 10);

        assertThat(first.markdown()).isEqualTo(second.markdown());
        assertThat(first.estimatedTokenCount()).isEqualTo(second.estimatedTokenCount());
        assertThat(first.chunks())
                .extracting(ContextPackChunk::path)
                .containsExactlyElementsOf(second.chunks().stream()
                        .map(ContextPackChunk::path)
                        .toList());
    }

    @Test
    void generatesValidMarkdownWhenNoMatchesAreFound() {
        indexingService.index("src/Main.java", "class Main {\n  void run() {}\n}\n");

        ContextPackResult result = contextPackService.generate("missing", 5);

        assertThat(result.chunksCount()).isZero();
        assertThat(result.includedChunkCount()).isZero();
        assertThat(result.truncated()).isFalse();
        assertThat(result.chunks()).isEmpty();
        assertThat(result.markdown())
                .contains("# Context Pack")
                .contains("Query: `missing`")
                .contains("Mode: `keyword`")
                .contains("Chunks: `0`")
                .contains("No matching chunks included.");
    }

    @Test
    void respectsLimit() {
        indexingService.index("src/One.java", "needle one\n");
        indexingService.index("src/Two.java", "needle two\n");
        indexingService.index("src/Three.java", "needle three\n");

        ContextPackResult result = contextPackService.generate("needle", 2);

        assertThat(result.chunksCount()).isEqualTo(2);
        assertThat(result.includedChunkCount()).isEqualTo(2);
        assertThat(result.chunks())
                .extracting(ContextPackChunk::path)
                .containsExactly("src/One.java", "src/Three.java");
        assertThat(result.markdown())
                .contains("Chunks: `2`")
                .doesNotContain("## File: `src/Two.java`");
    }

    @Test
    void detectsLanguagesFromFileExtensions() {
        indexingService.index("README.md", "needle docs\n");
        indexingService.index("src/main/resources/application.yml", "needle: config\n");

        ContextPackResult result = contextPackService.generate("needle", 10);

        assertThat(result.markdown())
                .contains("## File: `README.md`")
                .contains("```markdown\nneedle docs\n```")
                .contains("## File: `src/main/resources/application.yml`")
                .contains("```yaml\nneedle: config\n```");
    }
}
