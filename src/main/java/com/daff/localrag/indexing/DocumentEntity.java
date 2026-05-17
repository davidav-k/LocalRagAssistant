package com.daff.localrag.indexing;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "documents",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_documents_repository_profile_path",
                columnNames = {"repository_root", "profile", "path"}
        )
)
public class DocumentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "repository_root", nullable = false, columnDefinition = "TEXT")
    private String repositoryRoot;

    @Column(name = "profile", nullable = false, columnDefinition = "TEXT")
    private String profile;

    @Column(name = "path", nullable = false, columnDefinition = "TEXT")
    private String path;

    @Column(name = "content_hash", nullable = false, columnDefinition = "TEXT")
    private String contentHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "indexed_at", nullable = false)
    private Instant indexedAt;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;

    protected DocumentEntity() {
    }

    public DocumentEntity(String path, String contentHash) {
        this("manual", "all", path, contentHash);
    }

    public DocumentEntity(String repositoryRoot, String profile, String path, String contentHash) {
        this.repositoryRoot = repositoryRoot;
        this.profile = profile;
        this.path = path;
        this.contentHash = contentHash;
    }

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (indexedAt == null) {
            indexedAt = now;
        }
        if (lastSeenAt == null) {
            lastSeenAt = now;
        }
    }

    public UUID getId() {
        return id;
    }

    public String getRepositoryRoot() {
        return repositoryRoot;
    }

    public String getProfile() {
        return profile;
    }

    public String getPath() {
        return path;
    }

    public String getContentHash() {
        return contentHash;
    }

    public void setContentHash(String contentHash) {
        this.contentHash = contentHash;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getIndexedAt() {
        return indexedAt;
    }

    public void setIndexedAt(Instant indexedAt) {
        this.indexedAt = indexedAt;
    }

    public Instant getLastSeenAt() {
        return lastSeenAt;
    }

    public void setLastSeenAt(Instant lastSeenAt) {
        this.lastSeenAt = lastSeenAt;
    }
}
