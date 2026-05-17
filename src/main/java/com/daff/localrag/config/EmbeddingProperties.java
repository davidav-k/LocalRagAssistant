package com.daff.localrag.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@Setter
@Getter
@ConfigurationProperties(prefix = "app.embedding")
public class EmbeddingProperties {

    public static final int DEFAULT_DIMENSIONS = 1024;

    private boolean enabled = false;

    private String provider = "ollama";

    @NotBlank
    private String baseUrl = "http://localhost:5534";

    @NotBlank
    private String model = "mxbai-embed-large";

    @Min(1)
    private int timeoutSeconds = 30;

    @Min(1)
    private int dimensions = DEFAULT_DIMENSIONS;
}
