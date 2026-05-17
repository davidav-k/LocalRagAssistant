package com.daff.localrag;

import com.daff.localrag.config.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties({
        RepositoryProperties.class,
        EmbeddingProperties.class,
        IndexingProperties.class,
        RetrievalProperties.class,
        ContextPackProperties.class
})
public class LocalRagApplication {

    public static void main(String[] args) {
        SpringApplication.run(LocalRagApplication.class, args);
    }
}
