package com.daff.localrag.embedding;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OllamaEmbeddingResponseTest {

    @Test
    void toEmbeddingRejectsEmptyEmbedding() {
        OllamaEmbeddingResponse response = new OllamaEmbeddingResponse(List.of());

        assertThatThrownBy(response::toEmbedding)
                .isInstanceOf(EmbeddingException.class)
                .hasMessage("Ollama embedding response did not contain a non-empty embedding");
    }

    @Test
    void toEmbeddingReturnsImmutableCopy() {
        OllamaEmbeddingResponse response = new OllamaEmbeddingResponse(List.of(1.0, 2.0));

        assertThat(response.toEmbedding()).containsExactly(1.0, 2.0);
    }
}
