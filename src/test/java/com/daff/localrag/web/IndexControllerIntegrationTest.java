package com.daff.localrag.web;

import com.daff.localrag.indexing.ChunkRepository;
import com.daff.localrag.indexing.DocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class IndexControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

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
    void unchangedIndexRequestIsExposedWithoutBeingMarkedSkipped() throws Exception {
        String requestBody = """
                {
                  "path": "src/Main.java",
                  "content": "class Main { String value = \\"needle\\"; }"
                }
                """;

        mockMvc.perform(post("/api/index")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.indexed").value(true))
                .andExpect(jsonPath("$.skipped").value(false))
                .andExpect(jsonPath("$.unchanged").value(false));

        mockMvc.perform(post("/api/index")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.indexed").value(false))
                .andExpect(jsonPath("$.skipped").value(false))
                .andExpect(jsonPath("$.unchanged").value(true));
    }
}
