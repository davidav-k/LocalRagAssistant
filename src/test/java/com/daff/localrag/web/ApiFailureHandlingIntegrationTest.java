package com.daff.localrag.web;

import com.daff.localrag.indexing.RepositoryIndexingService;
import com.daff.localrag.scanner.ScanProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.daff.localrag.testsupport.JsonTestSupport.jsonString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ApiFailureHandlingIntegrationTest {

    @TempDir
    static Path allowedRoot;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RepositoryIndexingService repositoryIndexingService;

    @DynamicPropertySource
    static void repositoryProperties(DynamicPropertyRegistry registry) {
        registry.add("app.repository.allowed-root", () -> allowedRoot.toString());
    }

    @Test
    void indexingIoFailureUsesConciseCentralizedError() throws Exception {
        Path repo = Files.createDirectory(allowedRoot.resolve("index-failure-repo"));
        Path realRepo = repo.toRealPath();
        when(repositoryIndexingService.indexRepository(eq(realRepo), eq(ScanProfile.BACKEND)))
                .thenThrow(new IOException("permission denied at " + realRepo.resolve("secret.java")));

        mockMvc.perform(post("/api/index-repo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "repoPath": "%s",
                                  "profile": "backend"
                                }
                                """.formatted(jsonString(repo.toString()))))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value("Failed to index repository"))
                .andExpect(jsonPath("$.path").value("/api/index-repo"))
                .andExpect(jsonPath("$.fields").isArray())
                .andExpect(jsonPath("$.message", not(org.hamcrest.Matchers.containsString(repo.toString()))));
    }

    @Test
    void filesystemTraversalViolationUsesCentralizedError() throws Exception {
        Path outside = Files.createTempDirectory(allowedRoot.getParent(), "api-failure-outside-");
        Path traversal = allowedRoot.resolve("..").resolve(outside.getFileName());

        mockMvc.perform(post("/api/index-repo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "repoPath": "%s",
                                  "profile": "backend"
                                }
                                """.formatted(jsonString(traversal.toString()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Repository path must be under allowed root"))
                .andExpect(jsonPath("$.path").value("/api/index-repo"))
                .andExpect(jsonPath("$.fields").isArray());
    }
}
