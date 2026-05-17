package com.daff.localrag.contextpack;

import com.daff.localrag.config.ContextPackProperties;
import com.daff.localrag.retrieval.RetrievalMode;
import com.daff.localrag.retrieval.RetrievalService;
import com.daff.localrag.retrieval.RetrievedChunk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static com.daff.localrag.contextpack.ContextPackMarkdownAssertions.*;
import static com.daff.localrag.contextpack.ContextPackSnapshotAssertions.assertMatchesSnapshot;
import static com.daff.localrag.contextpack.ContextPackTestFixtures.chunk;
import static com.daff.localrag.contextpack.ContextPackTestFixtures.retrievalResult;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContextPackServiceSnapshotEdgeCaseTest {

    @Mock
    private RetrievalService retrievalService;

    private ContextPackProperties properties;
    private ContextPackService contextPackService;

    @BeforeEach
    void setUp() {
        properties = new ContextPackProperties();
        properties.setMaxEstimatedTokens(8000);
        contextPackService = new ContextPackService(retrievalService, properties);
    }

    @Test
    void generatedContextPackUsesStableLanguageFencesSnapshot() throws IOException {
        stubRetrieval("language query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/App.java", 0, 6.0, "class App {}", 1, 1),
                chunk("src/main/resources/application.yml", 0, 5.0, "app:\n  name: localrag", 1, 2),
                chunk("src/main/resources/data.json", 0, 4.0, "{\"name\":\"localrag\"}", 1, 1),
                chunk("pom.xml", 0, 3.0, "<project></project>", 1, 1),
                chunk("README.md", 0, 2.0, "# Local RAG", 1, 1),
                chunk("src/app.js", 0, 1.9, "const needle = true;", 1, 1),
                chunk("src/app.ts", 0, 1.8, "const needle: boolean = true;", 1, 1),
                chunk("src/index.html", 0, 1.7, "<main>needle</main>", 1, 1),
                chunk("src/styles.css", 0, 1.6, ".needle { display: block; }", 1, 1),
                chunk("db/schema.sql", 0, 1.5, "select 'needle';", 1, 1),
                chunk("notes/plain.unknown", 0, 1.0, "plain text note", 1, 1)
        ));

        ContextPackResult result = contextPackService.generate("language query", 10);

        assertMatchesSnapshot(getClass(), "language-fences-pack.md", result.markdown());
        assertValid(result.markdown());
        assertThat(result.markdown())
                .contains("```java")
                .contains("```yaml")
                .contains("```json")
                .contains("```xml")
                .contains("```markdown")
                .contains("```javascript")
                .contains("```typescript")
                .contains("```html")
                .contains("```css")
                .contains("```text");
    }

    @Test
    void corruptedOrIncompleteCandidatesAreFilteredGracefully() {
        stubRetrieval("edge query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/Valid.java", 0, 5.0, "class Valid {}", 1, 1),
                chunk("", 0, 4.0, "class MissingPath {}", 1, 1),
                chunk("src/Blank.java", 0, 3.0, "   \n", 1, 1),
                chunk("src/BadIndex.java", -1, 2.0, "class BadIndex {}", 1, 1),
                chunk("src/BadLines.java", 0, 1.0, "class BadLines {}", 3, 2),
                chunk("", "all", "src/MissingRoot.java", 0, 1.0, "class MissingRoot {}", 1, 1)
        ));

        ContextPackResult result = contextPackService.generate("edge query", 10);

        assertThat(result.chunksCount()).isEqualTo(6);
        assertThat(result.includedChunkCount()).isEqualTo(1);
        assertThat(result.chunks())
                .extracting(ContextPackChunk::path)
                .containsExactly("src/Valid.java");
        assertThat(result.markdown())
                .contains("## File: `src/Valid.java`")
                .doesNotContain("MissingPath")
                .doesNotContain("Blank")
                .doesNotContain("BadIndex")
                .doesNotContain("BadLines")
                .doesNotContain("MissingRoot");
        assertValid(result.markdown());
    }

    @Test
    void hybridDuplicatesAreSuppressedWithoutRepeatingFileHeaders() {
        stubRetrieval("hybrid duplicate query", 10, RetrievalMode.HYBRID, List.of(
                chunk("src/Service.java", 0, 9.0, "class Service {\n  void bestNeedle() {}\n}", 1, 3),
                chunk("src/Service.java", 1, 8.0, "class Service {\n  void bestNeedle() {}\n}", 1, 3),
                chunk("src/Service.java", 2, 7.0, "class Service {\n  void distinctNeedle() {}\n}", 4, 6),
                chunk("src/Other.java", 0, 6.0, "class Other {\n  void needle() {}\n}", 1, 3)
        ));

        ContextPackResult result = contextPackService.generate("hybrid duplicate query", 10, RetrievalMode.HYBRID);

        assertThat(result.chunksCount()).isEqualTo(4);
        assertThat(result.includedChunkCount()).isEqualTo(3);
        assertThat(result.markdown()).contains("### Chunk 0", "### Chunk 2");
        assertThat(result.markdown()).doesNotContain("### Chunk 1");
        assertThat(count(result.markdown(), "bestNeedle")).isEqualTo(1);
        assertFileHeaderCount(result.markdown(), "## File: `src/Service.java`", 1);
        assertValid(result.markdown());
    }

    @Test
    void unsupportedFileTypesUseTextFenceAndNormalizedPaths() {
        stubRetrieval("plain query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("/repos/localrag", "all", ".\\notes\\plan.custom", 0, 5.0, "needle plan", 1, 1)
        ));

        ContextPackResult result = contextPackService.generate("plain query", 10);

        assertThat(result.chunks())
                .extracting(ContextPackChunk::path)
                .containsExactly("notes/plan.custom");
        assertThat(result.markdown())
                .contains("## File: `notes/plan.custom`")
                .contains("```text\nneedle plan\n```");
        assertValid(result.markdown());
    }

    @Test
    void markdownValidationAllowsHashAndTrailingSpacesInsideCodeFences() {
        stubRetrieval("shell query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("scripts/run.sh", 0, 5.0, "#!/usr/bin/env bash\nprintf 'needle'  \ndone\n", 1, 3)
        ));

        ContextPackResult result = contextPackService.generate("shell query", 10);

        assertThat(result.markdown())
                .contains("```text\n#!/usr/bin/env bash\nprintf 'needle'  \ndone\n```");
        assertValid(result.markdown());
    }

    @Test
    void oversizedChunksAreDroppedAsWholeChunksWithoutBrokenMarkdown() {
        properties.setMaxEstimatedTokens(65);
        stubRetrieval("oversized query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/Huge.java", 0, 10.0, "needle ".repeat(100), 1, 1),
                chunk("src/Small.java", 0, 1.0, "needle small", 1, 1)
        ));

        ContextPackResult result = contextPackService.generate("oversized query", 10);

        assertThat(result.truncated()).isTrue();
        assertThat(result.includedChunkCount()).isEqualTo(1);
        assertThat(result.markdown())
                .contains("Chunks: `1`")
                .contains("## File: `src/Small.java`")
                .contains("```java\nneedle small\n```")
                .doesNotContain("## File: `src/Huge.java`");
        assertValid(result.markdown());
    }

    @Test
    void manyEqualScoreChunksKeepDeterministicPathAndChunkOrdering() {
        List<RetrievedChunk> chunks = new ArrayList<>();
        for (int index = 24; index >= 0; index--) {
            chunks.add(chunk("src/File%02d.java".formatted(index), 0, 1.0, "class File%02d {}".formatted(index), 1, 1));
        }
        stubRetrieval("many query", 25, RetrievalMode.KEYWORD, chunks);

        ContextPackResult first = contextPackService.generate("many query", 25);
        ContextPackResult second = contextPackService.generate("many query", 25);

        assertThat(second.markdown()).isEqualTo(first.markdown());
        assertThat(first.chunks())
                .extracting(ContextPackChunk::path)
                .startsWith("src/File00.java", "src/File01.java", "src/File02.java")
                .endsWith("src/File22.java", "src/File23.java", "src/File24.java");
        assertValid(first.markdown());
    }

    private void stubRetrieval(String query, int limit, RetrievalMode mode, List<RetrievedChunk> chunks) {
        when(retrievalService.retrieve(query, limit, mode, null, null))
                .thenReturn(retrievalResult(query, limit, mode, chunks));
    }
}
