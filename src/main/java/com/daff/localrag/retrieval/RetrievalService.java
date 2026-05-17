package com.daff.localrag.retrieval;

import com.daff.localrag.config.EmbeddingProperties;
import com.daff.localrag.config.RetrievalProperties;
import com.daff.localrag.embedding.EmbeddingClient;
import com.daff.localrag.indexing.ChunkEntity;
import com.daff.localrag.indexing.ChunkRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class RetrievalService {

    private static final Logger LOGGER = LoggerFactory.getLogger(RetrievalService.class);
    private static final double SCORE_EPSILON = 0.000000001;
    private static final double SCORE_PRECISION = 1_000_000.0;
    private static final int MAX_CANDIDATE_LIMIT = 1000;
    private static final double NEAR_DUPLICATE_LENGTH_RATIO = 0.82;
    private static final int DUPLICATE_LENGTH_BUCKET_SIZE = 64;

    private final ChunkRepository chunkRepository;
    private final EmbeddingProperties embeddingProperties;
    private final RetrievalProperties retrievalProperties;
    private final EmbeddingClient embeddingClient;
    private final SemanticChunkSearch semanticChunkSearch;

    @Transactional(readOnly = true)
    public RetrievalResult retrieve(String query, int limit) {
        return retrieve(query, limit, RetrievalMode.KEYWORD);
    }

    @Transactional(readOnly = true)
    public RetrievalResult retrieve(String query, int limit, String mode) {
        return retrieve(query, limit, RetrievalMode.fromRequestValue(mode));
    }

    @Transactional(readOnly = true)
    public RetrievalResult retrieve(String query, int limit, RetrievalMode mode) {
        return retrieve(query, limit, mode, null, null);
    }

    @Transactional(readOnly = true)
    public RetrievalResult retrieve(
            String query,
            int limit,
            String mode,
            String repositoryRoot,
            String profile
    ) {
        return retrieve(query, limit, RetrievalMode.fromRequestValue(mode), repositoryRoot, profile);
    }

    @Transactional(readOnly = true)
    public RetrievalResult retrieve(
            String query,
            int limit,
            RetrievalMode mode,
            String repositoryRoot,
            String profile
    ) {
        String normalizedQuery = validateQuery(query);
        validateLimit(limit);
        validateScope(repositoryRoot, profile);
        RetrievalMode retrievalMode = mode == null ? RetrievalMode.KEYWORD : mode;
        long startedAt = System.nanoTime();
        LOGGER.info(
                "[Retrieval] Retrieval started mode={} queryLength={} limit={} repositoryRoot={} profile={}",
                retrievalMode.value(),
                normalizedQuery.length(),
                limit,
                repositoryRoot,
                profile
        );

        if (retrievalMode == RetrievalMode.SEMANTIC) {
            return retrieveSemantic(normalizedQuery, limit, repositoryRoot, profile, startedAt);
        }
        if (retrievalMode == RetrievalMode.HYBRID) {
            return retrieveHybrid(normalizedQuery, limit, repositoryRoot, profile, startedAt);
        }

        return retrieveKeyword(normalizedQuery, limit, repositoryRoot, profile, startedAt);
    }

    private RetrievalResult retrieveKeyword(
            String normalizedQuery,
            int limit,
            String repositoryRoot,
            String profile,
            long startedAt
    ) {
        String normalizedQueryLower = normalizedQuery.toLowerCase(Locale.ROOT);
        int candidateLimit = candidateLimit(limit);
        List<ChunkEntity> matches = hasScope(repositoryRoot, profile)
                ? chunkRepository.findMatchesWithDocumentInScope(
                        normalizedQueryLower,
                        repositoryRoot,
                        profile,
                        PageRequest.of(0, candidateLimit)
                )
                : chunkRepository.findMatchesWithDocument(normalizedQueryLower, PageRequest.of(0, candidateLimit));
        List<RankedChunk> candidates = normalizeKeywordCandidates(matches.stream()
                .map(chunk -> toRankedChunk(chunk, normalizedQueryLower))
                .toList());
        StabilizedResults stabilizedResults = stabilizeResults(candidates, limit);
        logRetrievalCompleted(
                RetrievalMode.KEYWORD,
                matches.size(),
                0,
                matches.size(),
                stabilizedResults.suppressedCount(),
                stabilizedResults.chunks().size(),
                startedAt
        );

        return new RetrievalResult(normalizedQuery, limit, RetrievalMode.KEYWORD, stabilizedResults.chunks().size(), stabilizedResults.chunks());
    }

    private RetrievalResult retrieveSemantic(
            String normalizedQuery,
            int limit,
            String repositoryRoot,
            String profile,
            long startedAt
    ) {
        if (!embeddingProperties.isEnabled()) {
            throw new IllegalArgumentException("Semantic retrieval requires embeddings to be enabled.");
        }

        List<Double> queryEmbedding = embeddingClient.embed(normalizedQuery);
        int candidateLimit = candidateLimit(limit);
        List<SemanticChunkSearch.SemanticChunkMatch> matches = hasScope(repositoryRoot, profile)
                ? semanticChunkSearch.search(queryEmbedding, candidateLimit, repositoryRoot, profile)
                : semanticChunkSearch.search(queryEmbedding, candidateLimit);
        StabilizedResults stabilizedResults = stabilizeResults(matches.stream()
                .map(this::toRankedChunk)
                .toList(), limit);
        logRetrievalCompleted(
                RetrievalMode.SEMANTIC,
                0,
                matches.size(),
                matches.size(),
                stabilizedResults.suppressedCount(),
                stabilizedResults.chunks().size(),
                startedAt
        );

        return new RetrievalResult(normalizedQuery, limit, RetrievalMode.SEMANTIC, stabilizedResults.chunks().size(), stabilizedResults.chunks());
    }

    private RetrievalResult retrieveHybrid(
            String normalizedQuery,
            int limit,
            String repositoryRoot,
            String profile,
            long startedAt
    ) {
        if (!embeddingProperties.isEnabled()) {
            throw new IllegalArgumentException("Hybrid retrieval requires embeddings to be enabled.");
        }

        int candidateLimit = candidateLimit(limit);
        String normalizedQueryLower = normalizedQuery.toLowerCase(Locale.ROOT);
        List<Double> queryEmbedding = embeddingClient.embed(normalizedQuery);

        List<SemanticChunkSearch.SemanticChunkMatch> semanticMatches = hasScope(repositoryRoot, profile)
                ? semanticChunkSearch.search(queryEmbedding, candidateLimit, repositoryRoot, profile)
                : semanticChunkSearch.search(queryEmbedding, candidateLimit);
        List<ChunkEntity> keywordMatches = hasScope(repositoryRoot, profile)
                ? chunkRepository.findMatchesWithDocumentInScope(
                        normalizedQueryLower,
                        repositoryRoot,
                        profile,
                        PageRequest.of(0, candidateLimit)
                )
                : chunkRepository.findMatchesWithDocument(normalizedQueryLower, PageRequest.of(0, candidateLimit));

        List<RankedChunk> semanticCandidates = semanticMatches.stream()
                .map(this::toRankedChunk)
                .toList();
        List<RankedChunk> keywordCandidates = keywordMatches.stream()
                .map(chunk -> toRankedChunk(chunk, normalizedQueryLower))
                .toList();

        List<RankedChunk> mergedCandidates = mergeHybridCandidates(keywordCandidates, semanticCandidates);
        StabilizedResults stabilizedResults = stabilizeResults(mergedCandidates, limit);
        logRetrievalCompleted(
                RetrievalMode.HYBRID,
                keywordCandidates.size(),
                semanticCandidates.size(),
                mergedCandidates.size(),
                stabilizedResults.suppressedCount(),
                stabilizedResults.chunks().size(),
                startedAt
        );

        return new RetrievalResult(normalizedQuery, limit, RetrievalMode.HYBRID, stabilizedResults.chunks().size(), stabilizedResults.chunks());
    }

    private List<RankedChunk> mergeHybridCandidates(
            List<RankedChunk> keywordCandidates,
            List<RankedChunk> semanticCandidates
    ) {
        Map<ChunkKey, HybridCandidate> candidates = new TreeMap<>();
        double maxKeywordScore = keywordCandidates.stream()
                .mapToDouble(RankedChunk::keywordScore)
                .max()
                .orElse(0.0);
        double maxSemanticScore = semanticCandidates.stream()
                .mapToDouble(RankedChunk::semanticScore)
                .max()
                .orElse(0.0);

        for (RankedChunk chunk : keywordCandidates) {
            ChunkKey key = chunk.key();
            HybridCandidate candidate = candidates.computeIfAbsent(key, ignored -> new HybridCandidate(chunk));
            candidate.chunk = bestRankedChunk(candidate.chunk, chunk);
            candidate.keywordScore = Math.max(candidate.keywordScore, chunk.keywordScore());
        }

        for (RankedChunk chunk : semanticCandidates) {
            ChunkKey key = chunk.key();
            HybridCandidate candidate = candidates.computeIfAbsent(key, ignored -> new HybridCandidate(chunk));
            candidate.chunk = bestRankedChunk(candidate.chunk, chunk);
            candidate.semanticScore = Math.max(candidate.semanticScore, chunk.semanticScore());
        }

        List<RankedChunk> mergedChunks = new ArrayList<>();
        for (HybridCandidate candidate : candidates.values()) {
            double normalizedKeywordScore = normalizeKeywordScore(candidate.keywordScore, maxKeywordScore);
            double semanticScore = normalizeSemanticScore(candidate.semanticScore, maxSemanticScore);
            double hybridScore = retrievalProperties.effectiveKeywordWeight() * normalizedKeywordScore
                    + retrievalProperties.effectiveSemanticWeight() * semanticScore;
            RankedChunk chunk = candidate.chunk;

            LOGGER.debug(
                    "Hybrid score path={} chunkIndex={} semanticScore={} keywordScore={} normalizedKeywordScore={} finalScore={}",
                    chunk.path(),
                    chunk.chunkIndex(),
                    semanticScore,
                    candidate.keywordScore,
                    normalizedKeywordScore,
                    normalizeUnitScore(hybridScore)
            );

            mergedChunks.add(chunk.withScores(normalizeUnitScore(hybridScore), normalizedKeywordScore, semanticScore));
        }

        return mergedChunks;
    }

    private StabilizedResults stabilizeResults(List<RankedChunk> candidates, int limit) {
        List<RetrievedChunk> results = new ArrayList<>();
        Set<String> seenContentKeys = new HashSet<>();
        Map<Integer, List<String>> seenContentKeysByLengthBucket = new HashMap<>();
        Map<String, List<LineRange>> acceptedLineRangesByFile = new HashMap<>();
        Map<String, Integer> chunksPerFile = new HashMap<>();
        String previousFile = null;
        int consecutiveFromFile = 0;
        int suppressedCount = 0;

        CandidateNormalization candidateNormalization = normalizeCandidates(candidates);
        suppressedCount += candidateNormalization.suppressedCount();
        List<RankedChunk> sortedCandidates = candidateNormalization.chunks();

        for (RankedChunk candidate : sortedCandidates) {
            if (!hasValidMetadata(candidate)) {
                suppressedCount++;
                LOGGER.debug("Suppressed invalid retrieval chunk path={} chunkIndex={}", candidate.path(), candidate.chunkIndex());
                continue;
            }
            if (candidate.content().isBlank()) {
                suppressedCount++;
                LOGGER.debug("Suppressed blank retrieval chunk path={} chunkIndex={}", candidate.path(), candidate.chunkIndex());
                continue;
            }
            String duplicateKey = normalizedDuplicateKey(candidate.content());
            if (isDuplicateOrNearDuplicate(duplicateKey, seenContentKeys, seenContentKeysByLengthBucket)) {
                suppressedCount++;
                LOGGER.debug("Suppressed duplicate retrieval chunk path={} chunkIndex={}", candidate.path(), candidate.chunkIndex());
                continue;
            }

            String fileKey = candidate.repositoryRoot() + "\n" + candidate.profile() + "\n" + candidate.path();
            if (overlapsAcceptedFileRegion(candidate, acceptedLineRangesByFile.getOrDefault(fileKey, List.of()))) {
                suppressedCount++;
                LOGGER.debug("Suppressed overlapping retrieval chunk path={} chunkIndex={} startLine={} endLine={}",
                        candidate.path(), candidate.chunkIndex(), candidate.startLine(), candidate.endLine());
                continue;
            }
            int fileCount = chunksPerFile.getOrDefault(fileKey, 0);
            if (fileCount >= retrievalProperties.getMaxChunksPerFile()) {
                suppressedCount++;
                LOGGER.debug("Suppressed retrieval chunk because file limit was reached path={} chunkIndex={}",
                        candidate.path(), candidate.chunkIndex());
                continue;
            }
            int nextConsecutive = fileKey.equals(previousFile) ? consecutiveFromFile + 1 : 1;
            if (nextConsecutive > retrievalProperties.getMaxConsecutiveChunksPerFile()) {
                suppressedCount++;
                LOGGER.debug("Suppressed retrieval chunk because consecutive file limit was reached path={} chunkIndex={}",
                        candidate.path(), candidate.chunkIndex());
                continue;
            }

            results.add(candidate.toRetrievedChunk());
            seenContentKeys.add(duplicateKey);
            seenContentKeysByLengthBucket.computeIfAbsent(lengthBucket(duplicateKey), ignored -> new ArrayList<>())
                    .add(duplicateKey);
            acceptedLineRangesByFile.computeIfAbsent(fileKey, ignored -> new ArrayList<>())
                    .add(new LineRange(candidate.startLine(), candidate.endLine()));
            chunksPerFile.put(fileKey, fileCount + 1);
            previousFile = fileKey;
            consecutiveFromFile = nextConsecutive;

            LOGGER.debug("Accepted retrieval chunk path={} chunkIndex={} semanticScore={} keywordScore={} finalScore={}",
                    candidate.path(),
                    candidate.chunkIndex(),
                    candidate.semanticScore(),
                    candidate.keywordScore(),
                    candidate.finalScore());

            if (results.size() == limit) {
                break;
            }
        }

        LOGGER.debug(
                "[Retrieval] Ranking normalized candidatesBefore={} candidatesAfter={} suppressed={} accepted={}",
                candidates.size(),
                sortedCandidates.size(),
                suppressedCount,
                results.size()
        );

        return new StabilizedResults(List.copyOf(results), suppressedCount);
    }

    private RankedChunk toRankedChunk(ChunkEntity chunk, String normalizedQueryLower) {
        String content = normalizeContent(chunk.getContent());
        double score = countOccurrences(content, normalizedQueryLower);

        return new RankedChunk(
                chunk.getId(),
                normalizePath(chunk.getDocument().getRepositoryRoot()),
                normalizeScopeValue(chunk.getDocument().getProfile()),
                normalizePath(chunk.getDocument().getPath()),
                chunk.getChunkIndex(),
                content,
                chunk.getStartLine(),
                chunk.getEndLine(),
                content.length(),
                roundScore(score),
                roundScore(score),
                0.0
        );
    }

    private RankedChunk toRankedChunk(SemanticChunkSearch.SemanticChunkMatch match) {
        double score = normalizeUnitScore(1.0 / (1.0 + Math.max(0.0, match.distance())));
        String content = normalizeContent(match.content());

        return new RankedChunk(
                match.chunkId(),
                normalizePath(match.repositoryRoot()),
                normalizeScopeValue(match.profile()),
                normalizePath(match.path()),
                match.chunkIndex(),
                content,
                match.startLine(),
                match.endLine(),
                content.length(),
                score,
                0.0,
                score
        );
    }

    private record ChunkKey(String repositoryRoot, String profile, String path, int chunkIndex)
            implements Comparable<ChunkKey> {

        @Override
        public int compareTo(ChunkKey other) {
            return Comparator.comparing(ChunkKey::repositoryRoot, Comparator.nullsFirst(String::compareTo))
                    .thenComparing(ChunkKey::profile, Comparator.nullsFirst(String::compareTo))
                    .thenComparing(ChunkKey::path, Comparator.nullsFirst(String::compareTo))
                    .thenComparingInt(ChunkKey::chunkIndex)
                    .compare(this, other);
        }
    }

    private record LineRange(int startLine, int endLine) {
    }

    private record StabilizedResults(List<RetrievedChunk> chunks, int suppressedCount) {
    }

    private record CandidateNormalization(List<RankedChunk> chunks, int suppressedCount) {
    }

    private record RankedChunk(
            UUID chunkId,
            String repositoryRoot,
            String profile,
            String path,
            int chunkIndex,
            String content,
            int startLine,
            int endLine,
            int charCount,
            double finalScore,
            double keywordScore,
            double semanticScore
    ) {

        private ChunkKey key() {
            return new ChunkKey(repositoryRoot, profile, path, chunkIndex);
        }

        private RankedChunk withScores(double finalScore, double keywordScore, double semanticScore) {
            return new RankedChunk(
                    chunkId,
                    repositoryRoot,
                    profile,
                    path,
                    chunkIndex,
                    content,
                    startLine,
                    endLine,
                    charCount,
                    finalScore,
                    keywordScore,
                    semanticScore
            );
        }

        private RetrievedChunk toRetrievedChunk() {
            return new RetrievedChunk(
                    repositoryRoot,
                    profile,
                    path,
                    chunkIndex,
                    content,
                    startLine,
                    endLine,
                    charCount,
                    roundScore(finalScore),
                    roundScore(keywordScore),
                    roundScore(semanticScore)
            );
        }
    }

    private static class HybridCandidate {

        private RankedChunk chunk;
        private double keywordScore;
        private double semanticScore;

        private HybridCandidate(RankedChunk chunk) {
            this.chunk = chunk;
        }
    }

    private int candidateLimit(int limit) {
        long candidateLimit = (long) limit * Math.max(1, retrievalProperties.getCandidateMultiplier());
        if (candidateLimit > MAX_CANDIDATE_LIMIT) {
            LOGGER.debug(
                    "Clamped retrieval candidate limit requestedLimit={} candidateMultiplier={} candidateLimit={} maxCandidateLimit={}",
                    limit,
                    retrievalProperties.getCandidateMultiplier(),
                    candidateLimit,
                    MAX_CANDIDATE_LIMIT
            );
            return MAX_CANDIDATE_LIMIT;
        }
        return (int) candidateLimit;
    }

    private int compareRankedChunks(RankedChunk left, RankedChunk right) {
        int finalScoreCompare = compareScoreDescending(left.finalScore(), right.finalScore());
        if (finalScoreCompare != 0) {
            return finalScoreCompare;
        }
        return Comparator.comparing(RankedChunk::path, Comparator.nullsFirst(String::compareTo))
                .thenComparingInt(RankedChunk::chunkIndex)
                .thenComparing(RankedChunk::repositoryRoot, Comparator.nullsFirst(String::compareTo))
                .thenComparing(RankedChunk::profile, Comparator.nullsFirst(String::compareTo))
                .thenComparing(chunk -> chunk.chunkId() == null ? "" : chunk.chunkId().toString())
                .compare(left, right);
    }

    private int compareScoreDescending(double left, double right) {
        if (Math.abs(left - right) <= SCORE_EPSILON) {
            return 0;
        }
        return Double.compare(right, left);
    }

    private double normalizeKeywordScore(double keywordScore, double maxKeywordScore) {
        if (maxKeywordScore <= 0.0) {
            return 0.0;
        }
        return normalizeUnitScore(keywordScore / maxKeywordScore);
    }

    private List<RankedChunk> normalizeKeywordCandidates(List<RankedChunk> candidates) {
        double maxKeywordScore = candidates.stream()
                .mapToDouble(RankedChunk::keywordScore)
                .max()
                .orElse(0.0);
        return candidates.stream()
                .map(candidate -> {
                    double normalizedScore = normalizeKeywordScore(candidate.keywordScore(), maxKeywordScore);
                    return candidate.withScores(normalizedScore, normalizedScore, candidate.semanticScore());
                })
                .toList();
    }

    private double normalizeSemanticScore(double semanticScore, double maxSemanticScore) {
        if (maxSemanticScore <= 0.0) {
            return 0.0;
        }
        return normalizeUnitScore(semanticScore / maxSemanticScore);
    }

    private double normalizeUnitScore(double score) {
        if (!Double.isFinite(score) || score < 0.0) {
            return 0.0;
        }
        if (score > 1.0) {
            return 1.0;
        }
        return roundScore(score);
    }

    private static double roundScore(double score) {
        if (!Double.isFinite(score)) {
            return 0.0;
        }
        return Math.round(score * SCORE_PRECISION) / SCORE_PRECISION;
    }

    private CandidateNormalization normalizeCandidates(List<RankedChunk> candidates) {
        List<RankedChunk> sortableCandidates = new ArrayList<>();
        int suppressedCount = 0;

        for (RankedChunk candidate : candidates) {
            if (!hasValidMetadata(candidate)) {
                suppressedCount++;
                LOGGER.debug("Suppressed invalid retrieval candidate path={} chunkIndex={}",
                        candidate == null ? null : candidate.path(),
                        candidate == null ? null : candidate.chunkIndex());
                continue;
            }
            if (candidate.content() == null || candidate.content().isBlank()) {
                suppressedCount++;
                LOGGER.debug("Suppressed blank retrieval candidate path={} chunkIndex={}",
                        candidate.path(), candidate.chunkIndex());
                continue;
            }
            sortableCandidates.add(normalizeRankedChunkScores(candidate));
        }

        List<RankedChunk> sortedCandidates = sortableCandidates.stream()
                .sorted(this::compareRankedChunks)
                .toList();
        Map<UUID, RankedChunk> candidatesByChunkId = new LinkedHashMap<>();
        Map<ChunkKey, RankedChunk> candidatesByChunkKey = new LinkedHashMap<>();
        List<RankedChunk> acceptedCandidates = new ArrayList<>();

        for (RankedChunk candidate : sortedCandidates) {
            if (candidate.chunkId() != null && candidatesByChunkId.containsKey(candidate.chunkId())) {
                suppressedCount++;
                continue;
            }
            if (candidatesByChunkKey.containsKey(candidate.key())) {
                suppressedCount++;
                continue;
            }
            if (candidate.chunkId() != null) {
                candidatesByChunkId.put(candidate.chunkId(), candidate);
            }
            candidatesByChunkKey.put(candidate.key(), candidate);
            acceptedCandidates.add(candidate);
        }

        return new CandidateNormalization(List.copyOf(acceptedCandidates), suppressedCount);
    }

    private RankedChunk normalizeRankedChunkScores(RankedChunk candidate) {
        return candidate.withScores(
                roundScore(candidate.finalScore()),
                roundScore(candidate.keywordScore()),
                roundScore(candidate.semanticScore())
        );
    }

    private RankedChunk bestRankedChunk(RankedChunk current, RankedChunk candidate) {
        if (current == null) {
            return candidate;
        }
        return compareRankedChunks(candidate, current) < 0 ? candidate : current;
    }

    private boolean hasValidMetadata(RankedChunk candidate) {
        return candidate != null
                && hasText(candidate.repositoryRoot())
                && hasText(candidate.profile())
                && hasText(candidate.path())
                && candidate.chunkIndex() >= 0
                && candidate.startLine() > 0
                && candidate.endLine() >= candidate.startLine()
                && candidate.charCount() >= 0
                && Double.isFinite(candidate.finalScore())
                && Double.isFinite(candidate.keywordScore())
                && Double.isFinite(candidate.semanticScore());
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String normalizeContent(String content) {
        if (content == null) {
            return "";
        }
        String normalized = content.replace("\r\n", "\n").replace('\r', '\n').stripTrailing();
        if (!Objects.equals(content, normalized)) {
            LOGGER.debug("Normalized retrieval content whitespace originalLength={} normalizedLength={}",
                    content.length(), normalized.length());
        }
        return normalized;
    }

    private String normalizePath(String path) {
        if (path == null) {
            return "";
        }
        String normalized = path.trim().replace('\\', '/');
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        return normalized;
    }

    private String normalizeScopeValue(String value) {
        return value == null ? "" : value.trim();
    }

    private String normalizedDuplicateKey(String content) {
        return content.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    private boolean isDuplicateOrNearDuplicate(
            String duplicateKey,
            Set<String> seenContentKeys,
            Map<Integer, List<String>> seenContentKeysByLengthBucket
    ) {
        if (duplicateKey.isBlank()) {
            return false;
        }
        if (seenContentKeys.contains(duplicateKey)) {
            return true;
        }

        for (String seenContentKey : nearDuplicateCandidates(duplicateKey, seenContentKeysByLengthBucket)) {
            if (isNearDuplicate(duplicateKey, seenContentKey)) {
                return true;
            }
        }

        return false;
    }

    private List<String> nearDuplicateCandidates(
            String duplicateKey,
            Map<Integer, List<String>> seenContentKeysByLengthBucket
    ) {
        int minLength = (int) Math.ceil(duplicateKey.length() * NEAR_DUPLICATE_LENGTH_RATIO);
        int maxLength = (int) Math.floor(duplicateKey.length() / NEAR_DUPLICATE_LENGTH_RATIO);
        int minBucket = minLength / DUPLICATE_LENGTH_BUCKET_SIZE;
        int maxBucket = maxLength / DUPLICATE_LENGTH_BUCKET_SIZE;

        List<String> candidates = new ArrayList<>();
        for (int bucket = minBucket; bucket <= maxBucket; bucket++) {
            candidates.addAll(seenContentKeysByLengthBucket.getOrDefault(bucket, List.of()));
        }
        return candidates;
    }

    private int lengthBucket(String duplicateKey) {
        return duplicateKey.length() / DUPLICATE_LENGTH_BUCKET_SIZE;
    }

    private boolean isNearDuplicate(String left, String right) {
        int shorterLength = Math.min(left.length(), right.length());
        int longerLength = Math.max(left.length(), right.length());
        if (shorterLength == 0 || longerLength == 0) {
            return false;
        }
        if (shorterLength / (double) longerLength < NEAR_DUPLICATE_LENGTH_RATIO) {
            return false;
        }

        return left.contains(right) || right.contains(left);
    }

    private boolean overlapsAcceptedFileRegion(RankedChunk candidate, List<LineRange> acceptedRanges) {
        for (LineRange acceptedRange : acceptedRanges) {
            int overlapStart = Math.max(candidate.startLine(), acceptedRange.startLine());
            int overlapEnd = Math.min(candidate.endLine(), acceptedRange.endLine());
            if (overlapEnd < overlapStart) {
                continue;
            }

            int overlapLineCount = overlapEnd - overlapStart + 1;
            int candidateLineCount = candidate.endLine() - candidate.startLine() + 1;
            int acceptedLineCount = acceptedRange.endLine() - acceptedRange.startLine() + 1;
            int smallerRangeLineCount = Math.min(candidateLineCount, acceptedLineCount);
            if (overlapLineCount >= smallerRangeLineCount) {
                return true;
            }
        }

        return false;
    }

    private void logRetrievalCompleted(
            RetrievalMode mode,
            int keywordResultCount,
            int semanticResultCount,
            int mergedResultCount,
            int duplicateSuppressionCount,
            int finalChunkCount,
            long startedAt
    ) {
        long durationMs = (System.nanoTime() - startedAt) / 1_000_000L;
        LOGGER.debug(
                "[Retrieval] Ranking summary mode={} candidateCount={} deduplicatedCount={} suppressedCount={} finalResultCount={}",
                mode.value(),
                mergedResultCount,
                Math.max(0, mergedResultCount - duplicateSuppressionCount),
                duplicateSuppressionCount,
                finalChunkCount
        );
        LOGGER.info(
                "[Retrieval] Retrieval completed mode={} keywordResultCount={} semanticResultCount={} mergedResultCount={} duplicateSuppressionCount={} finalChunkCount={} durationMs={}",
                mode.value(),
                keywordResultCount,
                semanticResultCount,
                mergedResultCount,
                duplicateSuppressionCount,
                finalChunkCount,
                durationMs
        );
    }

    private String validateQuery(String query) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("query must not be blank");
        }

        return query.trim();
    }

    private void validateLimit(int limit) {
        if (limit < 1 || limit > 50) {
            throw new IllegalArgumentException("limit must be between 1 and 50");
        }
    }

    private void validateScope(String repositoryRoot, String profile) {
        if (repositoryRoot == null && profile == null) {
            return;
        }

        if (repositoryRoot == null || repositoryRoot.isBlank()) {
            throw new IllegalArgumentException("repositoryRoot must not be blank when profile is provided");
        }

        if (profile == null || profile.isBlank()) {
            throw new IllegalArgumentException("profile must not be blank when repositoryRoot is provided");
        }
    }

    private boolean hasScope(String repositoryRoot, String profile) {
        return repositoryRoot != null && profile != null;
    }

    /**
     * Counts non-overlapping literal matches. For example, "aa" in "aaa" scores as 1.
     */
    private double countOccurrences(String content, String normalizedQueryLower) {
        String normalizedContent = content.toLowerCase(Locale.ROOT);
        int occurrences = 0;
        int searchFrom = 0;

        while (searchFrom < normalizedContent.length()) {
            int matchIndex = normalizedContent.indexOf(normalizedQueryLower, searchFrom);
            if (matchIndex < 0) {
                break;
            }

            occurrences++;
            searchFrom = matchIndex + normalizedQueryLower.length();
        }

        return (double) occurrences;
    }
}
