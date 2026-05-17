package com.daff.localrag.embedding;

import java.util.List;

public record OllamaEmbeddingResponse(List<Double> embedding) {

    public List<Double> toEmbedding() {
        if (embedding == null || embedding.isEmpty()) {
            throw new EmbeddingException("Ollama embedding response did not contain a non-empty embedding");
        }

        return List.copyOf(embedding);
    }
}
