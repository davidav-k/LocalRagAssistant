package com.daff.localrag.retrieval;

import com.daff.localrag.embedding.VectorLiteralFormatter;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class SemanticChunkSearch {

    static final String SQL = """
            select
              d.repository_root,
              d.profile,
              d.path,
              c.chunk_index,
              c.content,
              c.start_line,
              c.end_line,
              c.char_count,
              c.id as chunk_id,
              (c.embedding <=> ?::vector) as distance
            from chunks c
            join documents d on d.id = c.document_id
            where c.embedding is not null
            order by c.embedding <=> ?::vector asc, d.path asc, c.chunk_index asc, d.repository_root asc, d.profile asc, c.id asc
            limit ?
            """;

    static final String SCOPED_SQL = """
            select
              d.repository_root,
              d.profile,
              d.path,
              c.chunk_index,
              c.content,
              c.start_line,
              c.end_line,
              c.char_count,
              c.id as chunk_id,
              (c.embedding <=> ?::vector) as distance
            from chunks c
            join documents d on d.id = c.document_id
            where c.embedding is not null
              and d.repository_root = ?
              and d.profile = ?
            order by c.embedding <=> ?::vector asc, d.path asc, c.chunk_index asc, c.id asc
            limit ?
            """;

    static final RowMapper<SemanticChunkMatch> SQL_ROW_MAPPER = (resultSet, rowNumber) -> new SemanticChunkMatch(
            resultSet.getString("repository_root"),
            resultSet.getString("profile"),
            resultSet.getString("path"),
            resultSet.getInt("chunk_index"),
            resultSet.getString("content"),
            resultSet.getInt("start_line"),
            resultSet.getInt("end_line"),
            resultSet.getInt("char_count"),
            resultSet.getObject("chunk_id", UUID.class),
            resultSet.getDouble("distance")
    );

    private final JdbcTemplate jdbcTemplate;
    private final VectorLiteralFormatter vectorLiteralFormatter;

    public List<SemanticChunkMatch> search(List<Double> queryEmbedding, int limit) {
        String vectorLiteral = vectorLiteralFormatter.format(queryEmbedding);

        return jdbcTemplate.query(
                SQL,
                SQL_ROW_MAPPER,
                vectorLiteral,
                vectorLiteral,
                limit
        );
    }

    public List<SemanticChunkMatch> search(
            List<Double> queryEmbedding,
            int limit,
            String repositoryRoot,
            String profile
    ) {
        String vectorLiteral = vectorLiteralFormatter.format(queryEmbedding);

        return jdbcTemplate.query(
                SCOPED_SQL,
                SQL_ROW_MAPPER,
                vectorLiteral,
                repositoryRoot,
                profile,
                vectorLiteral,
                limit
        );
    }

    public record SemanticChunkMatch(
            String repositoryRoot,
            String profile,
            String path,
            int chunkIndex,
            String content,
            int startLine,
            int endLine,
            int charCount,
            UUID chunkId,
            double distance
    ) {
        public SemanticChunkMatch(
                String path,
                int chunkIndex,
                String content,
                int startLine,
                int endLine,
                int charCount,
                double distance
        ) {
            this("manual", "all", path, chunkIndex, content, startLine, endLine, charCount, UUID.nameUUIDFromBytes(
                    (path + ":" + chunkIndex).getBytes(java.nio.charset.StandardCharsets.UTF_8)
            ), distance);
        }

        public SemanticChunkMatch(
                String repositoryRoot,
                String profile,
                String path,
                int chunkIndex,
                String content,
                int startLine,
                int endLine,
                int charCount,
                double distance
        ) {
            this(repositoryRoot, profile, path, chunkIndex, content, startLine, endLine, charCount, UUID.nameUUIDFromBytes(
                    (repositoryRoot + ":" + profile + ":" + path + ":" + chunkIndex).getBytes(
                            java.nio.charset.StandardCharsets.UTF_8
                    )
            ), distance);
        }
    }
}
