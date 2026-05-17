package com.daff.localrag.config;

import java.time.Duration;

import com.daff.localrag.embedding.DisabledEmbeddingClient;
import com.daff.localrag.embedding.EmbeddingClient;
import com.daff.localrag.embedding.OllamaEmbeddingClient;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class EmbeddingConfiguration {

    @Bean
    public EmbeddingClient embeddingClient(EmbeddingProperties properties) {
        if (!properties.isEnabled()) {
            return new DisabledEmbeddingClient();
        }

        if (!"ollama".equalsIgnoreCase(properties.getProvider())) {
            throw new IllegalStateException("Unsupported embedding provider: " + properties.getProvider());
        }

        Duration timeout = Duration.ofSeconds(properties.getTimeoutSeconds());
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);

        RestClient restClient = RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .requestFactory(requestFactory)
                .build();

        return new OllamaEmbeddingClient(restClient, properties.getModel());
    }
}
