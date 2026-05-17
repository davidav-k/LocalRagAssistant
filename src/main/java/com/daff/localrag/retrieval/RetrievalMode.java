package com.daff.localrag.retrieval;

import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

public enum RetrievalMode {
    KEYWORD("keyword"),
    SEMANTIC("semantic"),
    HYBRID("hybrid");

    private final String value;

    RetrievalMode(String value) {
        this.value = value;
    }

    public static RetrievalMode fromRequestValue(String value) {
        if (value == null || value.isBlank()) {
            return KEYWORD;
        }

        String normalizedValue = value.trim().toLowerCase(Locale.ROOT);
        for (RetrievalMode mode : values()) {
            if (mode.value.equals(normalizedValue)) {
                return mode;
            }
        }

        throw new IllegalArgumentException("mode must be keyword, semantic, or hybrid");
    }

    @JsonValue
    public String value() {
        return value;
    }
}
