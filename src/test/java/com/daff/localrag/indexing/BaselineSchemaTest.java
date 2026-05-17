package com.daff.localrag.indexing;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BaselineSchemaTest {

    @Test
    void schemaMigrationDeclaresPgvectorEmbeddingColumn() throws Exception {
        try (InputStream schemaStream = Objects.requireNonNull(
                getClass().getResourceAsStream("/db/migration/V1__baseline_schema.sql")
        )) {
            String schema = new String(schemaStream.readAllBytes(), StandardCharsets.UTF_8);

            assertThat(schema).contains("CREATE EXTENSION IF NOT EXISTS vector;");
            assertThat(schema).contains("embedding vector(1024)");
            assertThat(schema).contains("repository_root TEXT NOT NULL");
            assertThat(schema).contains("profile TEXT NOT NULL");
            assertThat(schema).contains("last_seen_at TIMESTAMP(6) WITH TIME ZONE NOT NULL");
            assertThat(schema).contains("indexed_at TIMESTAMP(6) WITH TIME ZONE NOT NULL");
            assertThat(schema).contains("ON DELETE CASCADE");
        }
    }
}
