package com.daff.localrag.web;

import com.daff.localrag.indexing.ChunkRepository;
import com.daff.localrag.indexing.DocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static com.daff.localrag.testsupport.JsonTestSupport.jsonString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class IndexRepositoryControllerIntegrationTest {

    @TempDir
    static Path allowedRoot;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private ChunkRepository chunkRepository;

    @DynamicPropertySource
    static void repositoryProperties(DynamicPropertyRegistry registry) {
        registry.add("app.repository.allowed-root", () -> allowedRoot.toString());
    }

    @BeforeEach
    void setUp() {
        chunkRepository.deleteAll();
        documentRepository.deleteAll();
    }

    @Test
    void indexRepositoryIndexesPathInsideAllowedRoot() throws Exception {
        Path repo = Files.createDirectory(allowedRoot.resolve("index-repo"));
        Path sourceFile = repo.resolve("src/main/java/App.java");
        Files.createDirectories(sourceFile.getParent());
        Files.writeString(sourceFile, "class App {}\n");

        mockMvc.perform(post("/api/index-repo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "repoPath": "%s",
                                  "profile": "backend"
                                }
                """.formatted(jsonString(repo.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repositoryRoot").value(repo.toRealPath().toString()))
                .andExpect(jsonPath("$.profile").value("backend"))
                .andExpect(jsonPath("$.scannedFiles").value(1))
                .andExpect(jsonPath("$.indexedFiles").value(1))
                .andExpect(jsonPath("$.updatedFiles").value(0))
                .andExpect(jsonPath("$.unchangedFiles").value(0))
                .andExpect(jsonPath("$.deletedFiles").value(0))
                .andExpect(jsonPath("$.skippedFiles").value(0))
                .andExpect(jsonPath("$.totalChunks").isNumber())
                .andExpect(jsonPath("$.totalEmbeddings").value(0))
                .andExpect(jsonPath("$.batchCount").value(1))
                .andExpect(jsonPath("$.cleanupDurationMs").isNumber())
                .andExpect(jsonPath("$.durationMs").isNumber());
    }

    @Test
    void indexRepositoryRejectsInvalidPath() throws Exception {
        mockMvc.perform(post("/api/index-repo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "repoPath": "/path/that/does/not/exist",
                                  "profile": "backend"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Repository path must point to an existing directory"));
    }
}
