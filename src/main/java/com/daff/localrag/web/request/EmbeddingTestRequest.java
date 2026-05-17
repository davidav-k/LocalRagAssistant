package com.daff.localrag.web.request;

import jakarta.validation.constraints.NotBlank;

public record EmbeddingTestRequest(
        @NotBlank(message = ValidationMessages.EMBEDDING_TEXT_REQUIRED) String text
) {
}
