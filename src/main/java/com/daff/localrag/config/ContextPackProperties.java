package com.daff.localrag.config;

import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@Setter
@Getter
@ConfigurationProperties(prefix = "app.context-pack")
public class ContextPackProperties {

    @Min(1)
    private int maxEstimatedTokens = 8000;
}
