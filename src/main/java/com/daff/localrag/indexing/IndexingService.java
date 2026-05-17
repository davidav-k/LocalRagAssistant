package com.daff.localrag.indexing;

import com.daff.localrag.chunking.ChunkingOptions;
import com.daff.localrag.chunking.ChunkingService;
import com.daff.localrag.chunking.TextChunk;
import com.daff.localrag.config.EmbeddingProperties;
import com.daff.localrag.config.IndexingProperties;
import com.daff.localrag.embedding.EmbeddingClient;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.ReentrantLock;

@Service
@RequiredArgsConstructor
@Slf4j
public class IndexingService {

    private static final String PENDING_CONTENT_HASH = "__PENDING_INDEXING__";

    private final DocumentRepository documentRepository;
    private final ChunkRepository chunkRepository;
    private final ChunkingService chunkingService;
    private final EmbeddingProperties embeddingProperties;
    private final IndexingProperties indexingProperties;
    private final EmbeddingClient embeddingClient;
    private final ChunkEmbeddingWriter chunkEmbeddingWriter;
    private final TransactionTemplate transactionTemplate;
    private final EntityManager entityManager;
    private final Clock clock;
    private final ConcurrentMap<String, ReentrantLock> pathLocks = new ConcurrentHashMap<>();

    public IndexingResult index(String path, String content) {
        return index("manual", "all", path, content);
    }

    public IndexingResult index(String repositoryRoot, String profile, String path, String content) {
        return index(repositoryRoot, profile, path, content, Instant.now());
    }

    public IndexingResult index(
            String repositoryRoot,
            String profile,
            String path,
            String content,
            Instant lastSeenAt
    ) {
        validateInput(repositoryRoot, profile, path, content, lastSeenAt);
        String lockKey = lockKey(repositoryRoot, profile, path);
        acquirePathLock(lockKey);

        try {
            return indexLocked(repositoryRoot, profile, path, content, lastSeenAt);
        } finally {
            releasePathLock(lockKey);
        }
    }

    public void markSeen(String repositoryRoot, String profile, String path, Instant lastSeenAt) {
        validateScope(repositoryRoot, profile, path, lastSeenAt);
        transactionTemplate.executeWithoutResult(status -> documentRepository
                .findByRepositoryRootAndProfileAndPathForUpdate(repositoryRoot, profile, path)
                .ifPresent(document -> {
                    document.setLastSeenAt(lastSeenAt);
                    documentRepository.save(document);
                }));
    }

    private IndexingResult indexLocked(
            String repositoryRoot,
            String profile,
            String path,
            String content,
            Instant lastSeenAt
    ) {
        if (content.isBlank()) {
            return skipEmptyContent(repositoryRoot, profile, path);
        }

        String contentHash = sha256(content);
        IndexingResult unchangedResult = markUnchangedIfPresent(repositoryRoot, profile, path, contentHash, lastSeenAt);

        if (unchangedResult != null) {
            return unchangedResult;
        }

        List<TextChunk> textChunks = chunkingService.chunk(path, content, ChunkingOptions.defaults());
        if (textChunks.size() > indexingProperties.getMaxChunksPerFile()) {
            markSeenIfPresent(repositoryRoot, profile, path, lastSeenAt);
            log.warn(
                    "[Indexing] Skipping file with too many chunks repo={} profile={} path={} chunks={} maxChunksPerFile={}",
                    repositoryRoot,
                    profile,
                    path,
                    textChunks.size(),
                    indexingProperties.getMaxChunksPerFile()
            );
            return new IndexingResult(path, false, 0, 0, 0, true, false, false, false);
        }

        return transactionTemplate.execute(status -> writeIndex(
                repositoryRoot,
                profile,
                path,
                contentHash,
                lastSeenAt,
                textChunks
        ));
    }

    private IndexingResult skipEmptyContent(String repositoryRoot, String profile, String path) {
        transactionTemplate.executeWithoutResult(status -> documentRepository
                .findByRepositoryRootAndProfileAndPathForUpdate(repositoryRoot, profile, path)
                .ifPresent(document -> {
                    chunkRepository.deleteByDocumentId(document.getId());
                    chunkRepository.flush();
                    documentRepository.delete(document);
                }));
        log.debug("[Indexing] Skipping empty repository file repo={} profile={} path={}", repositoryRoot, profile, path);
        return new IndexingResult(path, false, 0, 0, 0, true, false, false, false);
    }

    private IndexingResult markUnchangedIfPresent(
            String repositoryRoot,
            String profile,
            String path,
            String contentHash,
            Instant lastSeenAt
    ) {
        return transactionTemplate.execute(status -> documentRepository
                .findByRepositoryRootAndProfileAndPathForUpdate(repositoryRoot, profile, path)
                .filter(document -> document.getContentHash().equals(contentHash))
                .map(document -> {
                    document.setLastSeenAt(lastSeenAt);
                    documentRepository.save(document);
                    return new IndexingResult(path, false, 0, 0, 0, false, false, false, true);
                })
                .orElse(null));
    }

    private void markSeenIfPresent(String repositoryRoot, String profile, String path, Instant lastSeenAt) {
        transactionTemplate.executeWithoutResult(status -> documentRepository
                .findByRepositoryRootAndProfileAndPathForUpdate(repositoryRoot, profile, path)
                .ifPresent(document -> {
                    document.setLastSeenAt(lastSeenAt);
                    documentRepository.save(document);
                }));
    }

    private IndexingResult writeIndex(
            String repositoryRoot,
            String profile,
            String path,
            String contentHash,
            Instant lastSeenAt,
            List<TextChunk> textChunks
    ) {
        DocumentEntity existingDocument = documentRepository
                .findByRepositoryRootAndProfileAndPathForUpdate(repositoryRoot, profile, path)
                .orElse(null);

        if (existingDocument != null && existingDocument.getContentHash().equals(contentHash)) {
            existingDocument.setLastSeenAt(lastSeenAt);
            documentRepository.save(existingDocument);
            return new IndexingResult(path, false, 0, 0, 0, false, false, false, true);
        }

        boolean created = existingDocument == null;
        DocumentEntity document = prepareDocumentForIndexing(repositoryRoot, profile, path, existingDocument);
        ChunkWriteResult chunkWriteResult = writeChunksInBatches(document, textChunks);

        finalizeDocumentHash(document, contentHash, lastSeenAt);
        return new IndexingResult(
                path,
                true,
                chunkWriteResult.chunksStored(),
                chunkWriteResult.embeddingsStored(),
                chunkWriteResult.batchCount(),
                false,
                created,
                !created
        );
    }

    private ChunkWriteResult writeChunksInBatches(DocumentEntity document, List<TextChunk> textChunks) {
        if (textChunks.isEmpty()) {
            return new ChunkWriteResult(0, 0, 0);
        }

        int batchSize = indexingProperties.getBatchSize();
        int flushInterval = indexingProperties.getFlushInterval();
        int chunksStored = 0;
        int embeddingsStored = 0;
        int batchCount = 0;
        int batchesSinceFlush = 0;

        for (int fromIndex = 0; fromIndex < textChunks.size(); fromIndex += batchSize) {
            int toIndex = Math.min(fromIndex + batchSize, textChunks.size());
            DocumentEntity batchDocument = managedDocumentReference(document);
            List<TextChunk> batch = textChunks.subList(fromIndex, toIndex);
            List<ChunkEntity> chunkEntities = new ArrayList<>(batch.size());
            for (TextChunk chunk : batch) {
                chunkEntities.add(toChunkEntity(batchDocument, chunk));
            }
            List<ChunkEntity> savedChunks = chunkRepository.saveAll(chunkEntities);
            chunksStored += savedChunks.size();
            batchCount++;
            batchesSinceFlush++;

            if (embeddingProperties.isEnabled()) {
                chunkRepository.flush();
                List<List<Double>> embeddings = generateEmbeddings(batch);
                writeEmbeddings(savedChunks, embeddings);
                embeddingsStored += embeddings.size();
            }

            if (batchesSinceFlush >= flushInterval) {
                flushAndClearPersistenceContext();
                batchesSinceFlush = 0;
            }
        }

        flushAndClearPersistenceContext();
        return new ChunkWriteResult(chunksStored, embeddingsStored, batchCount);
    }

    private DocumentEntity managedDocumentReference(DocumentEntity document) {
        if (entityManager.contains(document)) {
            return document;
        }

        return entityManager.getReference(DocumentEntity.class, document.getId());
    }

    private List<List<Double>> generateEmbeddings(List<TextChunk> textChunks) {
        if (!embeddingProperties.isEnabled()) {
            return List.of();
        }

        List<List<Double>> embeddings = new ArrayList<>(textChunks.size());
        for (TextChunk chunk : textChunks) {
            embeddings.add(embeddingClient.embed(chunk.content()));
        }
        return embeddings;
    }

    private void flushAndClearPersistenceContext() {
        entityManager.flush();
        entityManager.clear();
    }

    private void writeEmbeddings(List<ChunkEntity> chunks, List<List<Double>> embeddings) {
        if (chunks.size() != embeddings.size()) {
            throw new IllegalStateException("Expected one embedding per chunk");
        }

        chunkEmbeddingWriter.writeEmbeddings(
                chunks.stream()
                        .map(ChunkEntity::getId)
                        .toList(),
                embeddings
        );
    }

    private void acquirePathLock(String path) {
        ReentrantLock lock = pathLocks.computeIfAbsent(path, ignored -> new ReentrantLock());
        lock.lock();
    }

    private void releasePathLock(String path) {
        ReentrantLock lock = pathLocks.get(path);
        if (lock == null) {
            return;
        }

        try {
            lock.unlock();
        } finally {
            if (!lock.isLocked() && !lock.hasQueuedThreads()) {
                pathLocks.remove(path, lock);
            }
        }
    }

    private DocumentEntity prepareDocumentForIndexing(
            String repositoryRoot,
            String profile,
            String path,
            DocumentEntity existingDocument
    ) {
        if (existingDocument == null) {
            return documentRepository.save(new DocumentEntity(repositoryRoot, profile, path, PENDING_CONTENT_HASH));
        }

        chunkRepository.deleteByDocumentId(existingDocument.getId());
        chunkRepository.flush();
        return existingDocument;
    }

    private void finalizeDocumentHash(
            DocumentEntity document,
            String contentHash,
            Instant lastSeenAt
    ) {
        document.setContentHash(contentHash);
        document.setIndexedAt(Instant.now(clock));
        document.setLastSeenAt(lastSeenAt);
        documentRepository.save(document);
    }

    private ChunkEntity toChunkEntity(DocumentEntity document, TextChunk chunk) {
        return new ChunkEntity(
                document,
                chunk.chunkIndex(),
                chunk.content(),
                chunk.startLine(),
                chunk.endLine(),
                chunk.charCount()
        );
    }

    private void validateInput(
            String repositoryRoot,
            String profile,
            String path,
            String content,
            Instant lastSeenAt
    ) {
        validateScope(repositoryRoot, profile, path, lastSeenAt);

        if (content == null) {
            throw new IllegalArgumentException("content must not be null");
        }
    }

    private void validateScope(String repositoryRoot, String profile, String path, Instant lastSeenAt) {
        if (repositoryRoot == null || repositoryRoot.isBlank()) {
            throw new IllegalArgumentException("repositoryRoot must not be blank");
        }

        if (profile == null || profile.isBlank()) {
            throw new IllegalArgumentException("profile must not be blank");
        }

        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("path must not be blank");
        }

        if (lastSeenAt == null) {
            throw new IllegalArgumentException("lastSeenAt must not be null");
        }
    }

    private String lockKey(String repositoryRoot, String profile, String path) {
        return repositoryRoot + '\u0000' + profile + '\u0000' + path;
    }

    private String sha256(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(content.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 algorithm is not available", exception);
        }
    }

    private record ChunkWriteResult(
            int chunksStored,
            int embeddingsStored,
            int batchCount
    ) {
    }
}
