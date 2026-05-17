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
import java.util.List;

import static com.daff.localrag.contextpack.ContextPackMarkdownAssertions.*;
import static com.daff.localrag.contextpack.ContextPackSnapshotAssertions.assertMatchesSnapshot;
import static com.daff.localrag.contextpack.ContextPackTestFixtures.chunk;
import static com.daff.localrag.contextpack.ContextPackTestFixtures.retrievalResult;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContextPackServiceStabilityTest {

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
    void generatedContextPackMatchesSimpleSnapshot() throws IOException {
        stubRetrieval("simple query", 10, RetrievalMode.KEYWORD, simpleChunks());

        ContextPackResult result = contextPackService.generate("simple query", 10);

        assertMatchesSnapshot(getClass(), "simple-pack.md", result.markdown());
        assertValid(result.markdown());
    }

    @Test
    void generatedContextPackMatchesGroupedSnapshot() throws IOException {
        stubRetrieval("grouped query", 10, RetrievalMode.HYBRID, List.of(
                chunk("src/zeta/Zeta.java", 0, 5.0, "class Zeta {\n  void needle() {}\n}", 1, 3),
                chunk("src/alpha/Alpha.java", 1, 5.0, "  void secondNeedle() {}\n", 4, 4),
                chunk("src/alpha/Alpha.java", 0, 5.0, "class Alpha {\n  void firstNeedle() {}\n}", 1, 3),
                chunk("docs/Usage.md", 0, 4.0, "# Usage\n\nRun the needle workflow.", 1, 3)
        ));

        ContextPackResult result = contextPackService.generate("grouped query", 10, RetrievalMode.HYBRID);

        assertMatchesSnapshot(getClass(), "grouped-pack.md", result.markdown());
        assertValid(result.markdown());
        assertThat(result.markdown()).containsSubsequence(
                "## File: `src/alpha/Alpha.java`",
                "### Chunk 0",
                "### Chunk 1",
                "## File: `src/zeta/Zeta.java`",
                "## File: `docs/Usage.md`"
        );
        assertFileHeaderCount(result.markdown(), "## File: `src/alpha/Alpha.java`", 1);
    }

    @Test
    void generatedContextPackMatchesTruncatedSnapshot() throws IOException {
        properties.setMaxEstimatedTokens(95);
        stubRetrieval("truncated query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/high/Keep.java", 0, 9.0, "class Keep {\n  void needle() {}\n}", 1, 3),
                chunk("src/mid/Maybe.java", 0, 3.0, "class Maybe {\n  void needle() {}\n}", 1, 3),
                chunk("src/low/Drop.java", 0, 1.0, "class Drop {\n  void needle() {}\n}", 1, 3)
        ));

        ContextPackResult result = contextPackService.generate("truncated query", 10);

        assertMatchesSnapshot(getClass(), "truncated-pack.md", result.markdown());
        assertValid(result.markdown());
        assertThat(result.truncated()).isTrue();
        assertThat(result.estimatedTokenCount()).isLessThanOrEqualTo(95);
        assertThat(result.chunks())
                .extracting(ContextPackChunk::path)
                .containsExactly("src/high/Keep.java", "src/mid/Maybe.java");
    }

    @Test
    void repeatedGenerationProducesByteIdenticalMarkdown() {
        stubRetrieval("deterministic query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/beta/Beta.java", 0, 2.0, "class Beta {\n  void needle() {}\n}", 1, 3),
                chunk("src/alpha/Alpha.java", 1, 2.0, "  void needleTwo() {}\n", 4, 4),
                chunk("src/alpha/Alpha.java", 0, 2.0, "class Alpha {\n  void needleOne() {}\n}", 1, 3),
                chunk("src/top/Top.java", 0, 5.0, "class Top {\n  void needle() {}\n}", 1, 3)
        ));

        String first = contextPackService.generate("deterministic query", 10).markdown();
        String second = contextPackService.generate("deterministic query", 10).markdown();
        String third = contextPackService.generate("deterministic query", 10).markdown();

        assertThat(second).isEqualTo(first);
        assertThat(third).isEqualTo(first);
        assertThat(first).containsSubsequence(
                "Query: `deterministic query`",
                "Files: `3`",
                "## File: `src/top/Top.java`",
                "## File: `src/alpha/Alpha.java`",
                "### Chunk 0",
                "### Chunk 1",
                "## File: `src/beta/Beta.java`"
        );
        assertValid(first);
    }

    @Test
    void suppressesExactDuplicateChunksAndPreservesBestRankedChunk() {
        stubRetrieval("duplicate query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/high/Keep.java", 0, 7.0, "class Keep {\n  void needle() {}\n}", 1, 3),
                chunk("src/copy/Copy.java", 0, 6.0, "class Keep {\n  void needle() {}\n}", 1, 3),
                chunk("src/other/Other.java", 0, 5.0, "class Other {\n  void needle() {}\n}", 1, 3)
        ));

        ContextPackResult result = contextPackService.generate("duplicate query", 10);

        assertThat(result.chunksCount()).isEqualTo(3);
        assertThat(result.includedChunkCount()).isEqualTo(2);
        assertThat(result.markdown()).contains("## File: `src/high/Keep.java`");
        assertThat(result.markdown()).doesNotContain("## File: `src/copy/Copy.java`");
        assertThat(count(result.markdown(), "class Keep")).isEqualTo(1);
        assertValid(result.markdown());
    }

    @Test
    void suppressesWhitespaceAndCaseNearDuplicateChunksWithoutDroppingDistinctChunks() {
        stubRetrieval("near duplicate query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/service/Service.java", 0, 8.0, "class Service {\n  void needle() {}\n}", 1, 3),
                chunk("src/service/Service.java", 1, 7.0, " CLASS service { \n   void NEEDLE() {}\n}\n", 2, 4),
                chunk("src/service/Service.java", 2, 6.0, "class Service {\n  void otherNeedle() {}\n}", 5, 7)
        ));

        ContextPackResult result = contextPackService.generate("near duplicate query", 10);

        assertThat(result.includedChunkCount()).isEqualTo(2);
        assertThat(result.markdown()).contains("### Chunk 0", "### Chunk 2");
        assertThat(result.markdown()).doesNotContain("### Chunk 1");
        assertValid(result.markdown());
    }

    @Test
    void preservesLeadingIndentationInsideChunkContent() {
        stubRetrieval("indented query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/service/Service.java", 4, 5.0, "    void run() {\n        call();\n    }\n\n", 10, 12)
        ));

        ContextPackResult result = contextPackService.generate("indented query", 10);

        assertThat(result.markdown())
                .contains("```java\n    void run() {\n        call();\n    }\n```");
        assertValid(result.markdown());
    }

    @Test
    void duplicateSuppressionIgnoresOuterWhitespaceWithoutChangingKeptContent() {
        stubRetrieval("whitespace duplicate query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/service/Keep.java", 0, 5.0, "    void needle() {}\n", 1, 1),
                chunk("src/service/Drop.java", 0, 4.0, "void needle() {}", 1, 1)
        ));

        ContextPackResult result = contextPackService.generate("whitespace duplicate query", 10);

        assertThat(result.includedChunkCount()).isEqualTo(1);
        assertThat(result.markdown()).contains("```java\n    void needle() {}\n```");
        assertThat(result.markdown()).doesNotContain("## File: `src/service/Drop.java`");
        assertValid(result.markdown());
    }

    @Test
    void repeatedDuplicateRetrievalInputDoesNotDominateContextPack() {
        stubRetrieval("repeated duplicate query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/repeated/A.java", 0, 5.0, "needle shared content", 1, 1),
                chunk("src/repeated/A.java", 1, 5.0, "needle shared content", 2, 2),
                chunk("src/repeated/A.java", 2, 5.0, "needle shared content", 3, 3),
                chunk("src/unique/B.java", 0, 4.0, "needle unique content", 1, 1)
        ));

        ContextPackResult result = contextPackService.generate("repeated duplicate query", 10);

        assertThat(result.chunksCount()).isEqualTo(4);
        assertThat(result.includedChunkCount()).isEqualTo(2);
        assertThat(count(result.markdown(), "needle shared content")).isEqualTo(1);
        assertThat(result.markdown()).contains("needle unique content");
        assertValid(result.markdown());
    }

    @Test
    void repeatedFileChunkCombinationsKeepHighestRankedOccurrence() {
        stubRetrieval("file duplicate query", 10, RetrievalMode.HYBRID, List.of(
                chunk("src/Service.java", 0, 8.0, "class Service {\n  void bestNeedle() {}\n}", 1, 3),
                chunk("src/Service.java", 0, 7.0, "class Service {\n  void staleNeedle() {}\n}", 1, 3),
                chunk("src/Service.java", 1, 6.0, "class Service {\n  void nextNeedle() {}\n}", 4, 6)
        ));

        ContextPackResult result = contextPackService.generate("file duplicate query", 10, RetrievalMode.HYBRID);

        assertThat(result.includedChunkCount()).isEqualTo(2);
        assertThat(result.markdown())
                .contains("bestNeedle")
                .contains("nextNeedle")
                .doesNotContain("staleNeedle");
        assertFileHeaderCount(result.markdown(), "## File: `src/Service.java`", 1);
        assertValid(result.markdown());
    }

    @Test
    void fileGroupPreservesRankedChunkOrderingWithinFile() {
        stubRetrieval("same file ranking query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/Service.java", 0, 4.0, "class Service {\n  void laterNeedle() {}\n}", 1, 3),
                chunk("src/Service.java", 2, 8.0, "class Service {\n  void earlierNeedle() {}\n}", 8, 10),
                chunk("src/Other.java", 0, 7.0, "class Other {\n  void needle() {}\n}", 1, 3)
        ));

        ContextPackResult result = contextPackService.generate("same file ranking query", 10);

        assertThat(result.markdown()).containsSubsequence(
                "## File: `src/Service.java`",
                "### Chunk 2",
                "### Chunk 0",
                "## File: `src/Other.java`"
        );
        assertValid(result.markdown());
    }

    @Test
    void groupsSameRelativePathByRepositoryAndProfile() {
        stubRetrieval("ambiguous path query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("/repos/one", "backend", "src/Main.java", 0, 5.0, "class OneMain {\n  void needle() {}\n}", 1, 3),
                chunk("/repos/two", "docs", "src/Main.java", 0, 4.0, "class TwoMain {\n  void needle() {}\n}", 1, 3)
        ));

        ContextPackResult result = contextPackService.generate("ambiguous path query", 10);

        assertThat(result.markdown())
                .contains("Files: `2`")
                .contains("## File: `src/Main.java` (`/repos/one`, `backend`)")
                .contains("## File: `src/Main.java` (`/repos/two`, `docs`)");
        assertThat(result.chunks())
                .extracting(ContextPackChunk::repositoryRoot, ContextPackChunk::profile, ContextPackChunk::path)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("/repos/one", "backend", "src/Main.java"),
                        org.assertj.core.groups.Tuple.tuple("/repos/two", "docs", "src/Main.java")
                );
        assertValid(result.markdown());
    }

    @Test
    void truncationKeepsHighestRankedWholeChunksAndValidMarkdown() {
        properties.setMaxEstimatedTokens(95);
        stubRetrieval("budget query", 10, RetrievalMode.KEYWORD, List.of(
                chunk("src/low/Low.java", 0, 1.0, "class Low {\n  void needle() {}\n}", 1, 3),
                chunk("src/high/High.java", 0, 10.0, "class High {\n  void needle() {}\n}", 1, 3),
                chunk("src/mid/Mid.java", 0, 5.0, "class Mid {\n  void needle() {}\n}", 1, 3)
        ));

        ContextPackResult result = contextPackService.generate("budget query", 10);

        assertThat(result.truncated()).isTrue();
        assertThat(result.estimatedTokenCount()).isLessThanOrEqualTo(95);
        assertThat(result.chunks())
                .extracting(ContextPackChunk::path)
                .containsExactly("src/high/High.java", "src/mid/Mid.java");
        assertThat(result.markdown())
                .contains("## File: `src/high/High.java`")
                .contains("## File: `src/mid/Mid.java`")
                .doesNotContain("## File: `src/low/Low.java`");
        assertValid(result.markdown());
    }

    private void stubRetrieval(String query, int limit, RetrievalMode mode, List<RetrievedChunk> chunks) {
        when(retrievalService.retrieve(query, limit, mode, null, null))
                .thenReturn(retrievalResult(query, limit, mode, chunks));
    }

    private List<RetrievedChunk> simpleChunks() {
        return List.of(
                chunk("src/main/java/com/example/App.java", 0, 3.0, "class App {\n  void runNeedle() {}\n}", 1, 3),
                chunk("README.md", 0, 1.0, "# Local RAG\n\nUse needle to find context.", 1, 3)
        );
    }
}
