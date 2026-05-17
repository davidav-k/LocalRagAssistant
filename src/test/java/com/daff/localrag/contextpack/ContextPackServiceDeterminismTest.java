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

import java.util.List;

import static com.daff.localrag.contextpack.ContextPackMarkdownAssertions.assertFileHeaderCount;
import static com.daff.localrag.contextpack.ContextPackMarkdownAssertions.assertValid;
import static com.daff.localrag.contextpack.ContextPackMarkdownAssertions.count;
import static com.daff.localrag.contextpack.ContextPackTestFixtures.chunk;
import static com.daff.localrag.contextpack.ContextPackTestFixtures.retrievalResult;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContextPackServiceDeterminismTest {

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
    void emptyResultProducesStableValidMarkdownWithMetadata() {
        stubRetrieval("missing symbol", 5, RetrievalMode.KEYWORD, List.of());

        ContextPackResult first = contextPackService.generate("missing symbol", 5);
        ContextPackResult second = contextPackService.generate("missing symbol", 5);

        assertThat(second.markdown()).isEqualTo(first.markdown());
        assertThat(first.markdown())
                .contains("# Context Pack")
                .contains("Query: `missing symbol`")
                .contains("Mode: `keyword`")
                .contains("Repository: `unscoped`")
                .contains("Profile: `unscoped`")
                .contains("Chunks: `0`")
                .contains("Truncated: `false`")
                .contains("No matching chunks included.")
                .doesNotContain("## File:");
        assertThat(first.includedChunkCount()).isZero();
        assertValid(first.markdown());
    }

    @Test
    void sameChunkRepeatedInRetrievalIsSuppressedDeterministically() {
        stubRetrieval("repeat query", 10, RetrievalMode.HYBRID, List.of(
                chunk("src/Service.java", 0, 9.0, "class Service {\n  void best() {}\n}", 1, 3),
                chunk("src/Service.java", 0, 8.0, "class Service {\n  void stale() {}\n}", 1, 3),
                chunk("src/Service.java", 1, 7.0, "class Service {\n  void neighbor() {}\n}", 4, 6)
        ));

        ContextPackResult first = contextPackService.generate("repeat query", 10, RetrievalMode.HYBRID);
        ContextPackResult second = contextPackService.generate("repeat query", 10, RetrievalMode.HYBRID);

        assertThat(second.markdown()).isEqualTo(first.markdown());
        assertThat(first.chunksCount()).isEqualTo(3);
        assertThat(first.includedChunkCount()).isEqualTo(2);
        assertThat(first.markdown())
                .contains("best()")
                .contains("neighbor()")
                .doesNotContain("stale()");
        assertFileHeaderCount(first.markdown(), "## File: `src/Service.java`", 1);
        assertValid(first.markdown());
    }

    @Test
    void normalizedDuplicateContentIsSuppressedButNeighboringChunksRemain() {
        stubRetrieval("normalized duplicate query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/Alpha.java", 0, 9.0, "class Alpha {\n  void needle() {}\n}", 1, 3),
                chunk("src/Beta.java", 0, 8.0, " CLASS alpha {   \n   void NEEDLE() {}\n}\n", 1, 3),
                chunk("src/Alpha.java", 1, 7.0, "class Alpha {\n  void nextNeedle() {}\n}", 4, 6)
        ));

        ContextPackResult result = contextPackService.generate("normalized duplicate query", 10);

        assertThat(result.includedChunkCount()).isEqualTo(2);
        assertThat(result.chunks())
                .extracting(ContextPackChunk::path, ContextPackChunk::chunkIndex)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("src/Alpha.java", 0),
                        org.assertj.core.groups.Tuple.tuple("src/Alpha.java", 1)
                );
        assertThat(result.markdown())
                .contains("### Chunk 0")
                .contains("### Chunk 1")
                .doesNotContain("## File: `src/Beta.java`");
        assertThat(count(result.markdown(), "void needle()")).isEqualTo(1);
        assertValid(result.markdown());
    }

    @Test
    void requiredLanguageFencesAreStableAndOrdered() {
        stubRetrieval("fence query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/App.java", 0, 6.0, "class App {}", 1, 1),
                chunk("src/application.yaml", 0, 5.0, "app:\n  name: localrag", 1, 2),
                chunk("README.md", 0, 4.0, "# Local RAG", 1, 1),
                chunk("data/settings.json", 0, 3.0, "{\"enabled\":true}", 1, 1),
                chunk("pom.xml", 0, 2.0, "<project></project>", 1, 1),
                chunk("notes/plain.custom", 0, 1.0, "plain note", 1, 1)
        ));

        String markdown = contextPackService.generate("fence query", 10).markdown();
        String repeatedMarkdown = contextPackService.generate("fence query", 10).markdown();

        assertThat(repeatedMarkdown).isEqualTo(markdown);
        assertThat(markdown).containsSubsequence(
                "```java\nclass App {}\n```",
                "```yaml\napp:\n  name: localrag\n```",
                "```markdown\n# Local RAG\n```",
                "```json\n{\"enabled\":true}\n```",
                "```xml\n<project></project>\n```",
                "```text\nplain note\n```"
        );
        assertValid(markdown);
    }

    @Test
    void tokenBudgetTruncationIsStableAndKeepsOnlyWholeChunks() {
        properties.setMaxEstimatedTokens(95);
        stubRetrieval("budget query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/KeepOne.java", 0, 9.0, "class KeepOne {\n  void needle() {}\n}", 1, 3),
                chunk("src/KeepTwo.java", 0, 8.0, "class KeepTwo {\n  void needle() {}\n}", 1, 3),
                chunk("src/Drop.java", 0, 7.0, "class Drop {\n  void needle() {}\n}", 1, 3)
        ));

        ContextPackResult first = contextPackService.generate("budget query", 10);
        ContextPackResult second = contextPackService.generate("budget query", 10);

        assertThat(second.markdown()).isEqualTo(first.markdown());
        assertThat(first.truncated()).isTrue();
        assertThat(first.estimatedTokenCount()).isLessThanOrEqualTo(95);
        assertThat(first.chunks())
                .extracting(ContextPackChunk::path)
                .containsExactly("src/KeepOne.java", "src/KeepTwo.java");
        assertThat(first.markdown())
                .contains("Truncated: `true`")
                .contains("## File: `src/KeepOne.java`")
                .contains("## File: `src/KeepTwo.java`")
                .doesNotContain("## File: `src/Drop.java`")
                .doesNotContain("class Dro");
        assertThat(count(first.markdown(), "```")).isEqualTo(4);
        assertValid(first.markdown());
    }

    @Test
    void metadataCodeSpansUseLongerDelimiterWhenValuesContainBackticks() {
        when(retrievalService.retrieve("query with `tick`", 10, RetrievalMode.KEYWORD, "/repos/`one`", "back`end"))
                .thenReturn(retrievalResult("query with `tick`", 10, RetrievalMode.KEYWORD, List.of(
                        chunk("/repos/`one`", "back`end", "src/`App`.java", 0, 5.0, "class App {}", 1, 1)
                )));

        String markdown = contextPackService.generate(
                "query with `tick`",
                10,
                RetrievalMode.KEYWORD,
                "/repos/`one`",
                "back`end"
        ).markdown();

        assertThat(markdown)
                .contains("Query: `` query with `tick` ``")
                .contains("Repository: `` /repos/`one` ``")
                .contains("Profile: ``back`end``")
                .contains("## File: ``src/`App`.java``");
        assertValid(markdown);
    }

    @Test
    void chunkFenceIsLongerThanBacktickRunsInsideContent() {
        stubRetrieval("fenced content query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("README.md", 0, 5.0, "# Example\n\n```java\nclass Demo {}\n```", 1, 5)
        ));

        String markdown = contextPackService.generate("fenced content query", 10).markdown();

        assertThat(markdown)
                .contains("````markdown\n# Example\n\n```java\nclass Demo {}\n```\n````");
        assertThat(markdown.lines().toList()).contains("````markdown");
        assertValid(markdown);
    }

    private void stubRetrieval(String query, int limit, RetrievalMode mode, List<RetrievedChunk> chunks) {
        when(retrievalService.retrieve(query, limit, mode, null, null))
                .thenReturn(retrievalResult(query, limit, mode, chunks));
    }
}
