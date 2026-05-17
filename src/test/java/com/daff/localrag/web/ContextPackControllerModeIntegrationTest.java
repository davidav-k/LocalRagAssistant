package com.daff.localrag.web;

import com.daff.localrag.contextpack.ContextPackResult;
import com.daff.localrag.contextpack.ContextPackService;
import com.daff.localrag.retrieval.RetrievalMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ContextPackControllerModeIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ContextPackService contextPackService;

    @BeforeEach
    void setUp() {
        reset(contextPackService);
    }

    @Test
    void semanticModeReturnsExpectedJsonShape() throws Exception {
        when(contextPackService.generate("repository indexing flow", 5, "semantic"))
                .thenReturn(new ContextPackResult(
                        "repository indexing flow",
                        5,
                        RetrievalMode.SEMANTIC,
                        0,
                        "# Context Pack\n\nQuery: `repository indexing flow`\nMode: `semantic`\nChunks: `0`\n",
                        List.of()
                ));

        mockMvc.perform(post("/api/context-pack")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "repository indexing flow",
                                  "limit": 5,
                                  "mode": "semantic"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("repository indexing flow"))
                .andExpect(jsonPath("$.limit").value(5))
                .andExpect(jsonPath("$.mode").value("semantic"))
                .andExpect(jsonPath("$.chunksCount").value(0))
                .andExpect(jsonPath("$.markdown").isString())
                .andExpect(jsonPath("$.chunks").isArray());
    }

    @Test
    void hybridModeIncludesHybridModeInMarkdown() throws Exception {
        when(contextPackService.generate("repository indexing flow", 5, "hybrid"))
                .thenReturn(new ContextPackResult(
                        "repository indexing flow",
                        5,
                        RetrievalMode.HYBRID,
                        0,
                        "# Context Pack\n\nQuery: `repository indexing flow`\nMode: `hybrid`\nChunks: `0`\n",
                        List.of()
                ));

        mockMvc.perform(post("/api/context-pack")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "repository indexing flow",
                                  "limit": 5,
                                  "mode": "hybrid"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("hybrid"))
                .andExpect(jsonPath("$.markdown").value(org.hamcrest.Matchers.containsString("Mode: `hybrid`")));
    }
}
