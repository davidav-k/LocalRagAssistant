package com.daff.localrag.web.response;

public record EmbeddingTestResponse(
        String model,
        int dimensions
) {
}
