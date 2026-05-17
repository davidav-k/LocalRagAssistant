package com.daff.localrag.indexing;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<DocumentEntity, UUID> {

    Optional<DocumentEntity> findByRepositoryRootAndProfileAndPath(String repositoryRoot, String profile, String path);

    long countByRepositoryRootAndProfile(String repositoryRoot, String profile);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select document
            from DocumentEntity document
            where document.repositoryRoot = :repositoryRoot
              and document.profile = :profile
              and document.path = :path
            """)
    Optional<DocumentEntity> findByRepositoryRootAndProfileAndPathForUpdate(
            @Param("repositoryRoot") String repositoryRoot,
            @Param("profile") String profile,
            @Param("path") String path
    );

    @Modifying
    @Query("""
            delete from DocumentEntity document
            where document.repositoryRoot = :repositoryRoot
              and document.profile = :profile
              and document.lastSeenAt < :lastSeenBefore
            """)
    int deleteByRepositoryRootAndProfileAndLastSeenAtBefore(
            @Param("repositoryRoot") String repositoryRoot,
            @Param("profile") String profile,
            @Param("lastSeenBefore") Instant lastSeenBefore
    );

    @Query("""
            select count(document)
            from DocumentEntity document
            where document.repositoryRoot = :repositoryRoot
              and document.profile = :profile
              and not exists (
                  select chunk.id
                  from ChunkEntity chunk
                  where chunk.document = document
              )
            """)
    long countEmptyDocumentsByRepositoryRootAndProfile(
            @Param("repositoryRoot") String repositoryRoot,
            @Param("profile") String profile
    );

    long countByRepositoryRootAndProfileAndLastSeenAtBefore(
            String repositoryRoot,
            String profile,
            Instant lastSeenBefore
    );

    @Query("""
            select document.path
            from DocumentEntity document
            where document.repositoryRoot = :repositoryRoot
              and document.profile = :profile
            order by document.path asc
            """)
    List<String> findPathsByRepositoryRootAndProfileOrderByPath(
            @Param("repositoryRoot") String repositoryRoot,
            @Param("profile") String profile
    );

    @Query(
            value = """
                    select count(*)
                    from (
                        select path
                        from documents
                        where repository_root = :repositoryRoot
                          and profile = :profile
                        group by path
                        having count(*) > 1
                    ) duplicate_paths
                    """,
            nativeQuery = true
    )
    long countDuplicatePathGroups(
            @Param("repositoryRoot") String repositoryRoot,
            @Param("profile") String profile
    );

    @Query("""
            select count(document)
            from DocumentEntity document
            where document.repositoryRoot = :repositoryRoot
              and (
                  document.profile is null
                  or trim(document.profile) = ''
                  or document.profile not in :allowedProfiles
              )
            """)
    long countInvalidScopeDocuments(
            @Param("repositoryRoot") String repositoryRoot,
            @Param("allowedProfiles") Collection<String> allowedProfiles
    );

    @Query(
            value = """
                    select count(*)
                    from documents
                    where repository_root = :repositoryRoot
                      and profile = :profile
                      and (
                          path is null
                          or trim(path) = ''
                          or content_hash is null
                          or trim(content_hash) = ''
                          or created_at is null
                          or indexed_at is null
                          or last_seen_at is null
                      )
                    """,
            nativeQuery = true
    )
    long countMissingMetadataDocuments(
            @Param("repositoryRoot") String repositoryRoot,
            @Param("profile") String profile
    );

    @Query(
            value = """
                    select count(*)
                    from documents
                    where repository_root = :repositoryRoot
                      and profile = :profile
                      and (
                          content_hash is null
                          or trim(content_hash) = ''
                          or content_hash = '__PENDING_INDEXING__'
                          or length(content_hash) <> 64
                      )
                    """,
            nativeQuery = true
    )
    long countInvalidHashDocuments(
            @Param("repositoryRoot") String repositoryRoot,
            @Param("profile") String profile
    );

    @Query(
            value = """
                    select count(*)
                    from documents
                    where repository_root = :repositoryRoot
                      and profile = :profile
                      and indexed_at < created_at
                    """,
            nativeQuery = true
    )
    long countInconsistentIndexedTimestampDocuments(
            @Param("repositoryRoot") String repositoryRoot,
            @Param("profile") String profile
    );
}
