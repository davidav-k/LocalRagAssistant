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

import static org.hamcrest.Matchers.hasItem;
import static com.daff.localrag.testsupport.JsonTestSupport.jsonString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RetrievalControllerIntegrationTest {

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
        mockMvc.perform(post("/api/retrieve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "",
                                  "limit": 5
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/api/retrieve"))
                .andExpect(jsonPath("$.fields[*].field", hasItem("query")));
    }

    @Test
    void invalidLimitReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/retrieve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "needle",
                                  "limit": 51
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/api/retrieve"))
                .andExpect(jsonPath("$.fields[*].field", hasItem("limit")));
    }

    @Test
    void validRequestReturnsExpectedJsonStructure() throws Exception {
        indexingService.index("src/main/java/com/example/Main.java", "class Main {\n  String value = \"IndexingService\";\n}\n");

        mockMvc.perform(post("/api/retrieve")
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
                .andExpect(jsonPath("$.resultsCount").value(1))
                .andExpect(jsonPath("$.chunks[0].repositoryRoot").value("manual"))
                .andExpect(jsonPath("$.chunks[0].profile").value("all"))
                .andExpect(jsonPath("$.chunks[0].path").value("src/main/java/com/example/Main.java"))
                .andExpect(jsonPath("$.chunks[0].chunkIndex").value(0))
                .andExpect(jsonPath("$.chunks[0].content").isString())
                .andExpect(jsonPath("$.chunks[0].startLine").value(1))
                .andExpect(jsonPath("$.chunks[0].endLine").value(3))
                .andExpect(jsonPath("$.chunks[0].charCount").isNumber())
                .andExpect(jsonPath("$.chunks[0].score").value(1.0));
    }

    @Test
    void homePageReturnsOk() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk());
    }

    @Test
    void scopedRequestReturnsOnlySelectedRepositoryAndProfile() throws Exception {
        Path repoOne = Files.createDirectories(tempDir.resolve("repo-one"));
        Path repoTwo = Files.createDirectories(tempDir.resolve("repo-two"));
        String repoOneRoot = repoOne.toRealPath().toString();
        String repoTwoRoot = repoTwo.toRealPath().toString();
        indexingService.index(repoOneRoot, "backend", "src/Main.java", "IndexingService from repo one\n");
        indexingService.index(repoTwoRoot, "backend", "src/Main.java", "IndexingService from repo two\n");
        indexingService.index(repoTwoRoot, "docs", "src/Main.java", "IndexingService from docs\n");

        mockMvc.perform(post("/api/retrieve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "repoPath": "%s",
                                  "profile": "backend",
                                  "query": "IndexingService",
                                  "limit": 5
                                }
                                """.formatted(jsonString(repoTwo.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repositoryRoot").value(repoTwoRoot))
                .andExpect(jsonPath("$.profile").value("backend"))
                .andExpect(jsonPath("$.resultsCount").value(1))
                .andExpect(jsonPath("$.chunks[0].repositoryRoot").value(normalizePath(repoTwoRoot)))
                .andExpect(jsonPath("$.chunks[0].profile").value("backend"))
                .andExpect(jsonPath("$.chunks[0].content").value(org.hamcrest.Matchers.containsString("repo two")));
    }

    @Test
    void invalidRepoPathReturnsBadRequest() throws Exception {
        Path missingRepo = tempDir.resolve("missing");

        mockMvc.perform(post("/api/retrieve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "repoPath": "%s",
                                  "profile": "backend",
                                  "query": "IndexingService",
                                  "limit": 5
                                }
                                """.formatted(jsonString(missingRepo.toString()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void invalidProfileReturnsBadRequest() throws Exception {
        Path repo = Files.createDirectories(tempDir.resolve("repo"));

        mockMvc.perform(post("/api/retrieve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "repoPath": "%s",
                                  "profile": "invalid",
                                  "query": "IndexingService",
                                  "limit": 5
                                }
                                """.formatted(jsonString(repo.toString()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void profileWithoutRepoPathReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/retrieve")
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

    @Test
    void explicitKeywordModeReturnsExpectedJsonStructure() throws Exception {
        indexingService.index("src/main/java/com/example/Main.java", "class Main {\n  String value = \"IndexingService\";\n}\n");

        mockMvc.perform(post("/api/retrieve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "IndexingService",
                                  "limit": 5,
                                  "mode": "keyword"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("keyword"))
                .andExpect(jsonPath("$.resultsCount").value(1));
    }

    @Test
    void invalidModeReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/retrieve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "IndexingService",
                                  "limit": 5,
                                  "mode": "unknown"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("mode must be keyword, semantic, or hybrid"));
    }

    @Test
    void malformedJsonReturnsCentralizedBadRequestError() throws Exception {
        mockMvc.perform(post("/api/retrieve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "IndexingService",
                                  "limit":
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/api/retrieve"));
    }

    @Test
    void repoPathWithoutProfileDefaultsToAllProfile() throws Exception {
        Path repo = Files.createDirectories(tempDir.resolve("repo-without-profile"));
        String repoRoot = repo.toRealPath().toString();

        mockMvc.perform(post("/api/retrieve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "repoPath": "%s",
                                  "query": "IndexingService",
                                  "limit": 5
                                }
                                """.formatted(jsonString(repo.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repositoryRoot").value(repoRoot))
                .andExpect(jsonPath("$.profile").value("all"))
                .andExpect(jsonPath("$.resultsCount").value(0));
    }

    private String normalizePath(String path) {
        return path.replace('\\', '/');
    }
}
