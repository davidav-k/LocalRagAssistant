package com.daff.localrag.embedding;

import java.util.List;

public class DisabledEmbeddingClient implements EmbeddingClient {

    private static final String MESSAGE = "Embeddings are disabled. Set app.embedding.enabled=true to enable local embeddings.";

    @Override
    public List<Double> embed(String text) {
        throw new EmbeddingException(MESSAGE);
    }
}
