package com.daff.localrag.web.response;

public record FieldErrorResponse(
        String field,
        String message
) {
}
