package com.daff.localrag.web;

import com.daff.localrag.indexing.ChunkRepository;
import com.daff.localrag.indexing.DocumentRepository;
import com.daff.localrag.indexing.IndexingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static com.daff.localrag.testsupport.JsonTestSupport.jsonString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ContextPackControllerIntegrationTest {

    @TempDir
    Path tempDir;

    @Autowired
    private MockMvc mockMvc;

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
    void invalidBlankQueryReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/context-pack")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "",
                                  "limit": 5
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/api/context-pack"))
                .andExpect(jsonPath("$.fields[*].field", hasItem("query")));
    }

    @Test
    void invalidLimitReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/context-pack")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "needle",
                                  "limit": 51
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/api/context-pack"))
                .andExpect(jsonPath("$.fields[*].field", hasItem("limit")));
    }

    @Test
    void validRequestReturnsExpectedJsonStructure() throws Exception {
        indexingService.index("src/main/java/com/example/Main.java", "class Main {\n  String value = \"IndexingService\";\n}\n");

        mockMvc.perform(post("/api/context-pack")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "IndexingService",
                                  "limit": 5
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("IndexingService"))
                .andExpect(jsonPath("$.limit").value(5))
                .andExpect(jsonPath("$.mode").value("keyword"))
                .andExpect(jsonPath("$.chunksCount").value(1))
                .andExpect(jsonPath("$.includedChunkCount").value(1))
                .andExpect(jsonPath("$.estimatedTokenCount").isNumber())
                .andExpect(jsonPath("$.truncated").value(false))
                .andExpect(jsonPath("$.markdown").isString())
                .andExpect(jsonPath("$.markdown").value(containsString("# Context Pack")))
                .andExpect(jsonPath("$.markdown").value(containsString("Mode: `keyword`")))
                .andExpect(jsonPath("$.markdown").value(containsString("## File: `src/main/java/com/example/Main.java`")))
                .andExpect(jsonPath("$.chunks[0].path").value("src/main/java/com/example/Main.java"))
                .andExpect(jsonPath("$.chunks[0].chunkIndex").value(0))
                .andExpect(jsonPath("$.chunks[0].startLine").value(1))
                .andExpect(jsonPath("$.chunks[0].endLine").value(3))
                .andExpect(jsonPath("$.chunks[0].score").value(1.0))
                .andExpect(jsonPath("$.chunks[0].content").isString());
    }

    @Test
    void scopedRequestIncludesRepositoryAndProfileInMarkdown() throws Exception {
        Path repo = Files.createDirectories(tempDir.resolve("repo"));
        String repositoryRoot = repo.toRealPath().toString();
        indexingService.index(repositoryRoot, "backend", "src/main/java/com/example/Main.java", "class Main { String value = \"IndexingService\"; }\n");
        indexingService.index(repositoryRoot, "docs", "README.md", "IndexingService docs should not match scoped backend result\n");

        mockMvc.perform(post("/api/context-pack")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "repoPath": "%s",
                                  "profile": "backend",
                                  "query": "IndexingService",
                                  "limit": 5
                                }
                                """.formatted(jsonString(repo.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repositoryRoot").value(repositoryRoot))
                .andExpect(jsonPath("$.profile").value("backend"))
                .andExpect(jsonPath("$.chunksCount").value(1))
                .andExpect(jsonPath("$.markdown").value(containsString("Repository: `%s`".formatted(repositoryRoot))))
                .andExpect(jsonPath("$.markdown").value(containsString("Profile: `backend`")))
                .andExpect(jsonPath("$.chunks[0].path").value("src/main/java/com/example/Main.java"));
    }

    @Test
    void profileWithoutRepoPathReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/context-pack")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "profile": "backend",
                                  "query": "IndexingService",
                                  "limit": 5
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("profile requires repoPath"));
    }
}
