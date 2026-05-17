package com.daff.localrag.embedding;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DisabledEmbeddingClientTest {

    @Test
    void embedThrowsClearException() {
        DisabledEmbeddingClient client = new DisabledEmbeddingClient();

        assertThatThrownBy(() -> client.embed("hello world"))
                .isInstanceOf(EmbeddingException.class)
                .hasMessage("Embeddings are disabled. Set app.embedding.enabled=true to enable local embeddings.");
    }
}
