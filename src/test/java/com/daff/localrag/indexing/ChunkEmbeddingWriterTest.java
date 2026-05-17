package com.daff.localrag.indexing;

import com.daff.localrag.config.EmbeddingProperties;
import com.daff.localrag.embedding.VectorLiteralFormatter;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ChunkEmbeddingWriterTest {

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

    private final EmbeddingProperties embeddingProperties = new EmbeddingProperties();

    private final ChunkEmbeddingWriter writer = new ChunkEmbeddingWriter(
            jdbcTemplate,
            new VectorLiteralFormatter(embeddingProperties)
    );

    @Test
    void rejectsEmbeddingsWithUnexpectedDimensionsBeforeWriting() {
        UUID chunkId = UUID.randomUUID();

        assertThatThrownBy(() -> writer.writeEmbedding(chunkId, List.of(0.1, 0.2, 0.3)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("embedding must have 1024 dimensions but had 3");

        verify(jdbcTemplate, never()).update(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()
        );
        verify(jdbcTemplate, never()).batchUpdate(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(BatchPreparedStatementSetter.class)
        );
    }

    @Test
    void rejectsNonFiniteEmbeddingValuesBeforeWriting() {
        UUID chunkId = UUID.randomUUID();
        List<Double> embedding = new ArrayList<>(Collections.nCopies(embeddingProperties.getDimensions(), 0.1));
        embedding.set(20, Double.NaN);

        assertThatThrownBy(() -> writer.writeEmbedding(chunkId, embedding))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("embedding values must be finite numbers");

        verify(jdbcTemplate, never()).update(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()
        );
        verify(jdbcTemplate, never()).batchUpdate(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(BatchPreparedStatementSetter.class)
        );
    }

    @Test
    void writesEmbeddingsWithJdbcBatchUpdate() {
        List<UUID> chunkIds = List.of(UUID.randomUUID(), UUID.randomUUID());
        List<Double> embedding = new ArrayList<>(Collections.nCopies(embeddingProperties.getDimensions(), 0.1));
        when(jdbcTemplate.batchUpdate(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(BatchPreparedStatementSetter.class)
        )).thenReturn(new int[]{1, 1});

        writer.writeEmbeddings(chunkIds, List.of(embedding, embedding));

        verify(jdbcTemplate).batchUpdate(
                org.mockito.ArgumentMatchers.eq("update chunks set embedding = ?::vector where id = ?"),
                org.mockito.ArgumentMatchers.any(BatchPreparedStatementSetter.class)
        );
        verify(jdbcTemplate, never()).update(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()
        );
    }

    @Test
    void acceptsJdbcSuccessNoInfoForBatchUpdates() {
        List<UUID> chunkIds = List.of(UUID.randomUUID(), UUID.randomUUID());
        List<Double> embedding = new ArrayList<>(Collections.nCopies(embeddingProperties.getDimensions(), 0.1));
        when(jdbcTemplate.batchUpdate(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(BatchPreparedStatementSetter.class)
        )).thenReturn(new int[]{1, Statement.SUCCESS_NO_INFO});

        writer.writeEmbeddings(chunkIds, List.of(embedding, embedding));

        verify(jdbcTemplate).batchUpdate(
                org.mockito.ArgumentMatchers.eq("update chunks set embedding = ?::vector where id = ?"),
                org.mockito.ArgumentMatchers.any(BatchPreparedStatementSetter.class)
        );
    }

    @Test
    void rejectsMismatchedBatchSizesBeforeWriting() {
        List<Double> embedding = new ArrayList<>(Collections.nCopies(embeddingProperties.getDimensions(), 0.1));

        assertThatThrownBy(() -> writer.writeEmbeddings(List.of(UUID.randomUUID()), List.of(embedding, embedding)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Expected one embedding per chunk");

        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void skipsEmptyEmbeddingBatch() {
        writer.writeEmbeddings(List.of(), List.of());

        verifyNoInteractions(jdbcTemplate);
    }
}
