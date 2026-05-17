package com.daff.localrag.web.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ContextPackRequest(
        @NotBlank(message = ValidationMessages.QUERY_REQUIRED) String query,
        @NotNull(message = ValidationMessages.LIMIT_REQUIRED)
        @Min(value = 1, message = ValidationMessages.LIMIT_RANGE)
        @Max(value = 50, message = ValidationMessages.LIMIT_RANGE) Integer limit,
        String mode,
        String repoPath,
        String profile
) {
}
