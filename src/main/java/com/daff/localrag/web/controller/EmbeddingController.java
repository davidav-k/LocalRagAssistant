package com.daff.localrag.web.controller;

import java.util.List;

import com.daff.localrag.config.EmbeddingProperties;
import com.daff.localrag.embedding.EmbeddingClient;
import com.daff.localrag.embedding.EmbeddingException;
import com.daff.localrag.web.request.EmbeddingTestRequest;
import com.daff.localrag.web.response.EmbeddingTestResponse;
import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class EmbeddingController {

    private final EmbeddingClient embeddingClient;

    private final EmbeddingProperties embeddingProperties;

    @GetMapping("/api/embeddings/test")
    public EmbeddingTestResponse testFromBrowser(
            @RequestParam(defaultValue = "local embeddings smoke test") String text
    ) {
        return testEmbedding(text);
    }

    @PostMapping("/api/embeddings/test")
    public EmbeddingTestResponse test(@Valid @RequestBody EmbeddingTestRequest request) {
        return testEmbedding(request.text());
    }

    private EmbeddingTestResponse testEmbedding(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Embedding text must not be blank");
        }

        try {
            List<Double> embedding = embeddingClient.embed(text);
            return new EmbeddingTestResponse(embeddingProperties.getModel(), embedding.size());
        } catch (EmbeddingException exception) {
            throw exception;
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new EmbeddingException("Failed to test local embeddings", exception);
        }
    }
}
