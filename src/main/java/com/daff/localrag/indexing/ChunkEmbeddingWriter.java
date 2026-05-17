package com.daff.localrag.indexing;

import com.daff.localrag.embedding.VectorLiteralFormatter;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;

@Component
public class ChunkEmbeddingWriter {

    private final JdbcTemplate jdbcTemplate;

    private final VectorLiteralFormatter vectorLiteralFormatter;

    public ChunkEmbeddingWriter(JdbcTemplate jdbcTemplate, VectorLiteralFormatter vectorLiteralFormatter) {
        this.jdbcTemplate = jdbcTemplate;
        this.vectorLiteralFormatter = vectorLiteralFormatter;
    }

    public void writeEmbedding(UUID chunkId, List<Double> embedding) {
        if (chunkId == null) {
            throw new IllegalArgumentException("chunkId must not be null");
        }

        String vectorLiteral = vectorLiteralFormatter.format(embedding);
        int rowsUpdated = jdbcTemplate.update(
                "update chunks set embedding = ?::vector where id = ?",
                vectorLiteral,
                chunkId
        );

        if (rowsUpdated != 1) {
            throw new IllegalStateException("Expected to update one chunk embedding but updated " + rowsUpdated);
        }
    }

    public void writeEmbeddings(List<UUID> chunkIds, List<List<Double>> embeddings) {
        if (chunkIds == null) {
            throw new IllegalArgumentException("chunkIds must not be null");
        }

        if (embeddings == null) {
            throw new IllegalArgumentException("embeddings must not be null");
        }

        if (chunkIds.size() != embeddings.size()) {
            throw new IllegalArgumentException("Expected one embedding per chunk");
        }

        if (chunkIds.isEmpty()) {
            return;
        }

        List<String> vectorLiterals = embeddings.stream()
                .map(vectorLiteralFormatter::format)
                .toList();

        int[] rowsUpdated = jdbcTemplate.batchUpdate(
                "update chunks set embedding = ?::vector where id = ?",
                new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement ps, int index) throws SQLException {
                        UUID chunkId = chunkIds.get(index);
                        if (chunkId == null) {
                            throw new IllegalArgumentException("chunkId must not be null");
                        }

                        ps.setString(1, vectorLiterals.get(index));
                        ps.setObject(2, chunkId);
                    }

                    @Override
                    public int getBatchSize() {
                        return chunkIds.size();
                    }
                }
        );

        for (int rows : rowsUpdated) {
            if (rows != 1 && rows != Statement.SUCCESS_NO_INFO) {
                throw new IllegalStateException("Expected to update one chunk embedding but updated " + rows);
            }
        }
    }
}
