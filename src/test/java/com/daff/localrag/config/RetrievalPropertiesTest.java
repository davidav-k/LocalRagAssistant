package com.daff.localrag.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class RetrievalPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfiguration.class);

    @Test
    void bindsGeneralRetrievalStabilizationSettingsOutsideHybridSection() {
        contextRunner
                .withPropertyValues(
                        "app.retrieval.candidate-multiplier=7",
                        "app.retrieval.max-chunks-per-file=4",
                        "app.retrieval.max-consecutive-chunks-per-file=3",
                        "app.retrieval.keyword-weight=0.25",
                        "app.retrieval.semantic-weight=0.75"
                )
                .run(context -> {
                    RetrievalProperties properties = context.getBean(RetrievalProperties.class);

                    assertThat(properties.getCandidateMultiplier()).isEqualTo(7);
                    assertThat(properties.getMaxChunksPerFile()).isEqualTo(4);
                    assertThat(properties.getMaxConsecutiveChunksPerFile()).isEqualTo(3);
                    assertThat(properties.getKeywordWeight()).isEqualTo(0.25);
                    assertThat(properties.getSemanticWeight()).isEqualTo(0.75);
                    assertThat(properties.effectiveKeywordWeight()).isEqualTo(0.25);
                    assertThat(properties.effectiveSemanticWeight()).isEqualTo(0.75);
                });
    }

    @Test
    void usesDocumentedHybridWeightDefaults() {
        contextRunner.run(context -> {
            RetrievalProperties properties = context.getBean(RetrievalProperties.class);

            assertThat(properties.effectiveKeywordWeight()).isEqualTo(0.4);
            assertThat(properties.effectiveSemanticWeight()).isEqualTo(0.6);
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(RetrievalProperties.class)
    private static class TestConfiguration {
    }
}
