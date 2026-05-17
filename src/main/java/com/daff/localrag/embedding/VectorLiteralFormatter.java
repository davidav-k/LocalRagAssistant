package com.daff.localrag.embedding;

import com.daff.localrag.config.EmbeddingProperties;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

@Component
public class VectorLiteralFormatter {

    private final EmbeddingProperties embeddingProperties;

    public VectorLiteralFormatter(EmbeddingProperties embeddingProperties) {
        this.embeddingProperties = embeddingProperties;
    }

    public String format(List<Double> embedding) {
        if (embedding == null || embedding.isEmpty()) {
            throw new IllegalArgumentException("embedding must not be empty");
        }

        int expectedDimensions = embeddingProperties.getDimensions();
        if (embedding.size() != expectedDimensions) {
            throw new IllegalArgumentException(
                    "embedding must have " + expectedDimensions + " dimensions but had " + embedding.size()
            );
        }

        return embedding.stream()
                .map(this::toVectorValue)
                .collect(Collectors.joining(",", "[", "]"));
    }

    private String toVectorValue(Double value) {
        if (value == null || !Double.isFinite(value)) {
            throw new IllegalArgumentException("embedding values must be finite numbers");
        }

        return Double.toString(value);
    }
}
