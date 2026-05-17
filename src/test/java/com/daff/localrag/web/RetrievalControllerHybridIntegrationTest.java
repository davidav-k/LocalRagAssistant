package com.daff.localrag.web;

import com.daff.localrag.embedding.EmbeddingClient;
import com.daff.localrag.indexing.ChunkEntity;
import com.daff.localrag.indexing.ChunkRepository;
import com.daff.localrag.indexing.DocumentEntity;
import com.daff.localrag.indexing.DocumentRepository;
import com.daff.localrag.retrieval.SemanticChunkSearch;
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

@SpringBootTest(properties = {
        "app.embedding.enabled=true",
        "app.embedding.dimensions=3"
})
@AutoConfigureMockMvc
class RetrievalControllerHybridIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ChunkRepository chunkRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @MockitoBean
    private EmbeddingClient embeddingClient;

    @MockitoBean
    private SemanticChunkSearch semanticChunkSearch;

    @BeforeEach
    void setUp() {
        chunkRepository.deleteAll();
        documentRepository.deleteAll();
        reset(embeddingClient, semanticChunkSearch);
    }

    @Test
    void hybridModeReturnsExpectedJsonShape() throws Exception {
        DocumentEntity document = documentRepository.save(new DocumentEntity("src/Main.java", "hash"));
        chunkRepository.save(new ChunkEntity(document, 0, "repository indexing flow\n", 1, 1, 26));

        List<Double> queryEmbedding = List.of(1.0, 0.0, 0.0);
        when(embeddingClient.embed("repository indexing flow")).thenReturn(queryEmbedding);
        when(semanticChunkSearch.search(queryEmbedding, 25)).thenReturn(List.of(
                new SemanticChunkSearch.SemanticChunkMatch(
                        "src/Main.java",
                        0,
                        "repository indexing flow\n",
                        1,
                        1,
                        26,
                        0.25
                )
        ));

        mockMvc.perform(post("/api/retrieve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "repository indexing flow",
                                  "limit": 5,
                                  "mode": "hybrid"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("repository indexing flow"))
                .andExpect(jsonPath("$.limit").value(5))
                .andExpect(jsonPath("$.mode").value("hybrid"))
                .andExpect(jsonPath("$.resultsCount").value(1))
                .andExpect(jsonPath("$.chunks[0].path").value("src/Main.java"))
                .andExpect(jsonPath("$.chunks[0].score").isNumber())
                .andExpect(jsonPath("$.chunks[0].keywordScore").value(1.0))
                .andExpect(jsonPath("$.chunks[0].semanticScore").isNumber());
    }
}
