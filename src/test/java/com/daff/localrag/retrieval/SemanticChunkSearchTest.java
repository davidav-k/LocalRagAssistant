package com.daff.localrag.retrieval;

import com.daff.localrag.config.EmbeddingProperties;
import com.daff.localrag.embedding.VectorLiteralFormatter;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class SemanticChunkSearchTest {

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

    private final EmbeddingProperties embeddingProperties = new EmbeddingProperties();

    private final SemanticChunkSearch search = new SemanticChunkSearch(
            jdbcTemplate,
            new VectorLiteralFormatter(embeddingProperties)
    );

    @Test
    void usesPgvectorCosineDistanceQueryWithFormattedVector() {
        embeddingProperties.setDimensions(3);
        when(jdbcTemplate.query(
                any(String.class),
                any(RowMapper.class),
                eq("[0.1,0.2,0.3]"),
                eq("[0.1,0.2,0.3]"),
                eq(5)
        )).thenReturn(List.of());

        List<SemanticChunkSearch.SemanticChunkMatch> results = search.search(List.of(0.1, 0.2, 0.3), 5);

        assertThat(results).isEmpty();
        verify(jdbcTemplate).query(
                eq(SemanticChunkSearch.SQL),
                any(RowMapper.class),
                eq("[0.1,0.2,0.3]"),
                eq("[0.1,0.2,0.3]"),
                eq(5)
        );
        assertThat(SemanticChunkSearch.SQL)
                .contains("c.embedding <=> ?::vector")
                .contains("where c.embedding is not null")
                .contains("order by c.embedding <=> ?::vector asc, d.path asc, c.chunk_index asc, d.repository_root asc, d.profile asc, c.id asc");
    }

    @Test
    void usesScopedPgvectorQueryWithRepositoryAndProfileFilters() {
        embeddingProperties.setDimensions(3);
        when(jdbcTemplate.query(
                any(String.class),
                any(RowMapper.class),
                eq("[0.1,0.2,0.3]"),
                eq("/repos/one"),
                eq("backend"),
                eq("[0.1,0.2,0.3]"),
                eq(5)
        )).thenReturn(List.of());

        List<SemanticChunkSearch.SemanticChunkMatch> results = search.search(
                List.of(0.1, 0.2, 0.3),
                5,
                "/repos/one",
                "backend"
        );

        assertThat(results).isEmpty();
        verify(jdbcTemplate).query(
                eq(SemanticChunkSearch.SCOPED_SQL),
                any(RowMapper.class),
                eq("[0.1,0.2,0.3]"),
                eq("/repos/one"),
                eq("backend"),
                eq("[0.1,0.2,0.3]"),
                eq(5)
        );
        assertThat(SemanticChunkSearch.SCOPED_SQL)
                .contains("where c.embedding is not null")
                .contains("and d.repository_root = ?")
                .contains("and d.profile = ?")
                .contains("order by c.embedding <=> ?::vector asc, d.path asc, c.chunk_index asc, c.id asc");
    }


    @Test
    void mapsRowsWithoutExposingEmbeddingValues() throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.getString("repository_root")).thenReturn("/repos/one");
        when(resultSet.getString("profile")).thenReturn("backend");
        when(resultSet.getString("path")).thenReturn("src/Main.java");
        when(resultSet.getInt("chunk_index")).thenReturn(2);
        when(resultSet.getString("content")).thenReturn("content");
        when(resultSet.getInt("start_line")).thenReturn(10);
        when(resultSet.getInt("end_line")).thenReturn(12);
        when(resultSet.getInt("char_count")).thenReturn(7);
        UUID chunkId = UUID.randomUUID();
        when(resultSet.getObject("chunk_id", UUID.class)).thenReturn(chunkId);
        when(resultSet.getDouble("distance")).thenReturn(0.25);

        SemanticChunkSearch.SemanticChunkMatch match = SemanticChunkSearch.SQL_ROW_MAPPER.mapRow(resultSet, 0);

        assertThat(match.repositoryRoot()).isEqualTo("/repos/one");
        assertThat(match.profile()).isEqualTo("backend");
        assertThat(match.path()).isEqualTo("src/Main.java");
        assertThat(match.chunkIndex()).isEqualTo(2);
        assertThat(match.content()).isEqualTo("content");
        assertThat(match.startLine()).isEqualTo(10);
        assertThat(match.endLine()).isEqualTo(12);
        assertThat(match.charCount()).isEqualTo(7);
        assertThat(match.chunkId()).isEqualTo(chunkId);
        assertThat(match.distance()).isEqualTo(0.25);
    }
}
