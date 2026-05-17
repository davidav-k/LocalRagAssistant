package com.daff.localrag.web;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static com.daff.localrag.testsupport.JsonTestSupport.jsonString;

@SpringBootTest
@AutoConfigureMockMvc
class ScanControllerIntegrationTest {

    @TempDir
    static Path allowedRoot;

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void repositoryProperties(DynamicPropertyRegistry registry) {
        registry.add("app.repository.allowed-root", () -> allowedRoot.toString());
    }

    @Test
    void indexPageReturnsOk() throws Exception {
        mockMvc.perform(get("/"))
            .andExpect(status().isOk());
    }

    @Test
    void scanAcceptsPathInsideAllowedRoot() throws Exception {
        Path repo = Files.createDirectory(allowedRoot.resolve("repo"));
        Files.writeString(repo.resolve("Main.java"), "class Main {}\n");

        mockMvc.perform(post("/api/scan")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "repoPath": "%s",
                          "profile": "backend"
                        }
                        """.formatted(jsonString(repo.toString()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.repoPath").value(repo.toRealPath().toString()))
            .andExpect(jsonPath("$.filesFound").value(1))
            .andExpect(jsonPath("$.filesAccepted").value(1))
            .andExpect(jsonPath("$.filesIgnored").value(0));
    }

    @Test
    void scanRejectsUnknownProfile() throws Exception {
        Path repo = Files.createDirectory(allowedRoot.resolve("unknown-profile-repo"));

        mockMvc.perform(post("/api/scan")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "repoPath": "%s",
                          "profile": "fullstack"
                        }
                        """.formatted(jsonString(repo.toString()))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(
                    "Unsupported scan profile 'fullstack'. Supported profiles: [all, backend, frontend, docs, tests]"
            ));
    }

    @Test
    void scanRejectsPathOutsideAllowedRoot() throws Exception {
        Path outsideRoot = Files.createTempDirectory(allowedRoot.getParent(), "outside-repo-root-");
        Path repo = Files.createDirectory(outsideRoot.resolve("repo"));

        mockMvc.perform(post("/api/scan")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "repoPath": "%s",
                          "profile": "backend"
                        }
                        """.formatted(jsonString(repo.toString()))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Repository path must be under allowed root"));
    }

    @Test
    void scanRejectsPathTraversalOutsideAllowedRoot() throws Exception {
        Path outsideRoot = Files.createTempDirectory(allowedRoot.getParent(), "outside-traversal-root-");
        Path repo = Files.createDirectory(outsideRoot.resolve("repo"));
        Path traversalPath = allowedRoot.resolve("..").resolve(outsideRoot.getFileName()).resolve(repo.getFileName());

        mockMvc.perform(post("/api/scan")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "repoPath": "%s",
                          "profile": "backend"
                        }
                        """.formatted(jsonString(traversalPath.toString()))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Repository path must be under allowed root"));
    }

    @Test
    void scanRejectsNonDirectoryInsideAllowedRoot() throws Exception {
        Path file = Files.writeString(allowedRoot.resolve("README.md"), "# Not a directory\n");

        mockMvc.perform(post("/api/scan")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "repoPath": "%s",
                          "profile": "backend"
                        }
                        """.formatted(jsonString(file.toString()))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Repository path must point to an existing directory"));
    }
}
