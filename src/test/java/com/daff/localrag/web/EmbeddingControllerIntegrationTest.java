package com.daff.localrag.web;

import java.util.List;

import com.daff.localrag.embedding.EmbeddingClient;
import com.daff.localrag.embedding.EmbeddingException;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasItem;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class EmbeddingControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EmbeddingClient embeddingClient;

    @Test
    void browserTestEndpointUsesDefaultText() throws Exception {
        when(embeddingClient.embed("local embeddings smoke test")).thenReturn(List.of(1.0, 2.0));

        mockMvc.perform(get("/api/embeddings/test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model").value("mxbai-embed-large"))
                .andExpect(jsonPath("$.dimensions").value(2));
    }

    @Test
    void blankTextReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/embeddings/test")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "text": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/api/embeddings/test"))
                .andExpect(jsonPath("$.fields[*].field", hasItem("text")));
    }

    @Test
    void blankBrowserTextReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/embeddings/test")
                        .param("text", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Embedding text must not be blank"))
                .andExpect(jsonPath("$.path").value("/api/embeddings/test"));
    }

    @Test
    void providerRuntimeFailureReturnsServiceUnavailable() throws Exception {
        when(embeddingClient.embed("hello world")).thenThrow(new RuntimeException("forced failure"));

        mockMvc.perform(post("/api/embeddings/test")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "text": "hello world"
                                }
                                """))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message").value("Failed to test local embeddings"))
                .andExpect(jsonPath("$.path").value("/api/embeddings/test"));
    }

    @Test
    void embeddingExceptionReturnsServiceUnavailableWithProviderMessage() throws Exception {
        when(embeddingClient.embed("hello world"))
                .thenThrow(new EmbeddingException("Failed to generate embedding with Ollama"));

        mockMvc.perform(post("/api/embeddings/test")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "text": "hello world"
                                }
                                """))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Service Unavailable"))
                .andExpect(jsonPath("$.message").value("Failed to generate embedding with Ollama"))
                .andExpect(jsonPath("$.path").value("/api/embeddings/test"))
                .andExpect(jsonPath("$.fields").isArray());
    }

    @Test
    void validRequestReturnsModelAndDimensions() throws Exception {
        when(embeddingClient.embed("hello world")).thenReturn(List.of(1.0, 2.0, 3.0));

        mockMvc.perform(post("/api/embeddings/test")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "text": "hello world"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model").value("mxbai-embed-large"))
                .andExpect(jsonPath("$.dimensions").value(3));
    }
}
