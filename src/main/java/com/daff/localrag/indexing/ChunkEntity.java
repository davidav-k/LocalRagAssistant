package com.daff.localrag.indexing;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "chunks",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_chunks_document_chunk_index",
                columnNames = {"document_id", "chunk_index"}
        ),
        indexes = @Index(name = "idx_chunks_document_id", columnList = "document_id")
)
public class ChunkEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "document_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_chunks_document")
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    private DocumentEntity document;

    @Column(name = "chunk_index", nullable = false)
    private int chunkIndex;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "start_line", nullable = false)
    private int startLine;

    @Column(name = "end_line", nullable = false)
    private int endLine;

    @Column(name = "char_count", nullable = false)
    private int charCount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ChunkEntity() {
    }

    public ChunkEntity(
            DocumentEntity document,
            int chunkIndex,
            String content,
            int startLine,
            int endLine,
            int charCount
    ) {
        this.document = document;
        this.chunkIndex = chunkIndex;
        this.content = content;
        this.startLine = startLine;
        this.endLine = endLine;
        this.charCount = charCount;
    }

    @PrePersist
    void prePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public DocumentEntity getDocument() {
        return document;
    }

    public int getChunkIndex() {
        return chunkIndex;
    }

    public String getContent() {
        return content;
    }

    public int getStartLine() {
        return startLine;
    }

    public int getEndLine() {
        return endLine;
    }

    public int getCharCount() {
        return charCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
