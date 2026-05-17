package com.daff.localrag.web.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import com.daff.localrag.chunking.ChunkingOptions;

public record ChunkRequest(
        @NotBlank(message = ValidationMessages.SOURCE_PATH_REQUIRED) String sourcePath,
        @NotNull(message = ValidationMessages.CONTENT_REQUIRED) String content,
        @Positive(message = ValidationMessages.MAX_CHARS_POSITIVE) int maxCharsPerChunk,
        @PositiveOrZero(message = ValidationMessages.OVERLAP_POSITIVE_OR_ZERO) int overlapChars
) {

    public ChunkingOptions toOptions() {
        return new ChunkingOptions(maxCharsPerChunk, overlapChars);
    }
}
