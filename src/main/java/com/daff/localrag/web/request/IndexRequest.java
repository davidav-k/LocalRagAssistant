package com.daff.localrag.web.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record IndexRequest(
        @NotBlank(message = ValidationMessages.PATH_REQUIRED) String path,
        @NotNull(message = ValidationMessages.CONTENT_REQUIRED) String content
) {
}
