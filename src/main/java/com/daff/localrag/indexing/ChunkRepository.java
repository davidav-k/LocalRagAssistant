package com.daff.localrag.indexing;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ChunkRepository extends JpaRepository<ChunkEntity, UUID> {

    @Modifying
    @Query("delete from ChunkEntity chunk where chunk.document.id = :documentId")
    int deleteByDocumentId(@Param("documentId") UUID documentId);

    @Query("""
            select chunk
            from ChunkEntity chunk
            join fetch chunk.document document
            where locate(:normalizedQuery, lower(chunk.content)) > 0
            order by (
                length(lower(chunk.content))
                - length(replace(lower(chunk.content), :normalizedQuery, ''))
            ) / length(:normalizedQuery) desc,
            document.path asc,
            chunk.chunkIndex asc,
            document.repositoryRoot asc,
            document.profile asc,
            chunk.id asc
            """)
    List<ChunkEntity> findMatchesWithDocument(
            @Param("normalizedQuery") String normalizedQuery,
            Pageable pageable
    );

    @Query("""
            select chunk
            from ChunkEntity chunk
            join fetch chunk.document document
            where document.repositoryRoot = :repositoryRoot
              and document.profile = :profile
              and locate(:normalizedQuery, lower(chunk.content)) > 0
            order by (
                length(lower(chunk.content))
                - length(replace(lower(chunk.content), :normalizedQuery, ''))
            ) / length(:normalizedQuery) desc,
            document.path asc,
            chunk.chunkIndex asc,
            chunk.id asc
            """)
    List<ChunkEntity> findMatchesWithDocumentInScope(
            @Param("normalizedQuery") String normalizedQuery,
            @Param("repositoryRoot") String repositoryRoot,
            @Param("profile") String profile,
            Pageable pageable
    );

    List<ChunkEntity> findByDocumentOrderByChunkIndex(DocumentEntity document);

    long countByDocument(DocumentEntity document);

    @Query(
            value = """
                    select count(*)
                    from chunks
                    where not exists (
                        select 1
                        from documents
                        where documents.id = chunks.document_id
                    )
                    """,
            nativeQuery = true
    )
    long countOrphanChunks();

    @Query("""
            select count(chunk)
            from ChunkEntity chunk
            join chunk.document document
            where document.repositoryRoot = :repositoryRoot
              and document.profile = :profile
            """)
    long countByRepositoryRootAndProfile(
            @Param("repositoryRoot") String repositoryRoot,
            @Param("profile") String profile
    );

    @Modifying
    @Query(
            value = """
                    delete from chunks
                    where not exists (
                        select 1
                        from documents
                        where documents.id = chunks.document_id
                    )
                    """,
            nativeQuery = true
    )
    int deleteOrphanChunks();
}
