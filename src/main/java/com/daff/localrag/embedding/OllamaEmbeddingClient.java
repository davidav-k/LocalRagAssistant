package com.daff.localrag.embedding;

import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@RequiredArgsConstructor
public class OllamaEmbeddingClient implements EmbeddingClient {

    private final RestClient restClient;

    private final String model;

    @Override
    public List<Double> embed(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Embedding text must not be blank");
        }

        try {
            OllamaEmbeddingResponse response = restClient.post()
                    .uri("/api/embeddings")
                    .body(new OllamaEmbeddingRequest(model, text))
                    .retrieve()
                    .body(OllamaEmbeddingResponse.class);

            if (response == null) {
                throw new EmbeddingException("Ollama embedding response was empty");
            }

            return response.toEmbedding();
        } catch (EmbeddingException exception) {
            throw exception;
        } catch (RestClientException exception) {
            throw new EmbeddingException("Failed to generate embedding with Ollama", exception);
        } catch (RuntimeException exception) {
            throw new EmbeddingException("Failed to read embedding response from Ollama", exception);
        }
    }
}
