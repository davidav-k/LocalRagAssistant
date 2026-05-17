package com.daff.localrag.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class IndexingPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfiguration.class);

    @Test
    void defaultsBatchSizeToOneHundred() {
        contextRunner.run(context -> {
            IndexingProperties properties = context.getBean(IndexingProperties.class);

            assertThat(properties.getBatchSize()).isEqualTo(100);
            assertThat(properties.isStrictConsistencyCheck()).isFalse();
        });
    }

    @Test
    void bindsBatchSizeFromConfiguration() {
        contextRunner
                .withPropertyValues(
                        "app.indexing.batch-size=25",
                        "app.indexing.strict-consistency-check=true"
                )
                .run(context -> {
                    IndexingProperties properties = context.getBean(IndexingProperties.class);

                    assertThat(properties.getBatchSize()).isEqualTo(25);
                    assertThat(properties.isStrictConsistencyCheck()).isTrue();
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(IndexingProperties.class)
    private static class TestConfiguration {
    }
}
