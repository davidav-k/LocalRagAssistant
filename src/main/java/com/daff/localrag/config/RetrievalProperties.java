package com.daff.localrag.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@Setter
@Getter
@ConfigurationProperties(prefix = "app.retrieval")
public class RetrievalProperties {

    @PositiveOrZero
    @DecimalMax("1.0")
    private double keywordWeight = 0.4;

    @PositiveOrZero
    @DecimalMax("1.0")
    private double semanticWeight = 0.6;

    @Min(1)
    private int candidateMultiplier = 5;

    @Min(1)
    private int maxChunksPerFile = 3;

    @Min(1)
    private int maxConsecutiveChunksPerFile = 2;

    public double effectiveKeywordWeight() {
        return keywordWeight;
    }

    public double effectiveSemanticWeight() {
        return semanticWeight;
    }

    @AssertTrue(message = "keywordWeight and semanticWeight must sum to approximately 1.0")
    public boolean isEffectiveWeightSumValid() {
        double sum = effectiveKeywordWeight() + effectiveSemanticWeight();
        return sum >= 0.99 && sum <= 1.01;
    }
}
