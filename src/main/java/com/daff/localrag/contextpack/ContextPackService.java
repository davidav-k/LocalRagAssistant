package com.daff.localrag.contextpack;

import com.daff.localrag.config.ContextPackProperties;
import com.daff.localrag.retrieval.RetrievalMode;
import com.daff.localrag.retrieval.RetrievalResult;
import com.daff.localrag.retrieval.RetrievalService;
import com.daff.localrag.retrieval.RetrievedChunk;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class ContextPackService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ContextPackService.class);
    private static final int TOKEN_CHARS = 4;
    private static final int TOKEN_SELECTION_ESTIMATE_PLACEHOLDER = 0;

    private final RetrievalService retrievalService;
    private final ContextPackProperties contextPackProperties;

    @Transactional(readOnly = true)
    public ContextPackResult generate(String query, int limit) {
        return generate(query, limit, RetrievalMode.KEYWORD);
    }

    @Transactional(readOnly = true)
    public ContextPackResult generate(String query, int limit, String mode) {
        return generate(query, limit, RetrievalMode.fromRequestValue(mode));
    }

    @Transactional(readOnly = true)
    public ContextPackResult generate(String query, int limit, RetrievalMode mode) {
        return generate(query, limit, mode, null, null);
    }

    @Transactional(readOnly = true)
    public ContextPackResult generate(
            String query,
            int limit,
            String mode,
            String repositoryRoot,
            String profile
    ) {
        return generate(query, limit, RetrievalMode.fromRequestValue(mode), repositoryRoot, profile);
    }

    @Transactional(readOnly = true)
    public ContextPackResult generate(
            String query,
            int limit,
            RetrievalMode mode,
            String repositoryRoot,
            String profile
    ) {
        long startedAt = System.nanoTime();
        RetrievalResult retrievalResult = retrievalService.retrieve(query, limit, mode, repositoryRoot, profile);
        int candidateChunkCount = retrievalResult.chunks().size();
        List<ContextPackChunk> candidateChunks = retrievalResult.chunks().stream()
                .map(this::toNormalizedContextPackChunk)
                .flatMap(Optional::stream)
                .sorted(this::compareChunksForContextPack)
                .toList();
        int validCandidateChunkCount = candidateChunks.size();
        candidateChunks = suppressDuplicateChunks(candidateChunks);
        LOGGER.debug(
                "Prepared context-pack chunks candidateChunkCount={} validChunkCount={} deduplicatedChunkCount={}",
                candidateChunkCount,
                validCandidateChunkCount,
                candidateChunks.size()
        );
        ChunkSelection selection = selectChunks(
                retrievalResult.query(),
                retrievalResult.mode(),
                repositoryRoot,
                profile,
                candidateChunks
        );
        String markdown = toMarkdown(
                retrievalResult.query(),
                retrievalResult.mode(),
                repositoryRoot,
                profile,
                selection.chunks(),
                selection.truncated(),
                selection.estimatedTokenCount()
        );
        int estimatedTokenCount = estimateTokens(markdown);
        for (int attempt = 0; attempt < 3; attempt++) {
            int previousEstimate = estimatedTokenCount;
            markdown = toMarkdown(
                    retrievalResult.query(),
                    retrievalResult.mode(),
                    repositoryRoot,
                    profile,
                    selection.chunks(),
                    selection.truncated(),
                    estimatedTokenCount
            );
            estimatedTokenCount = estimateTokens(markdown);
            if (estimatedTokenCount == previousEstimate) {
                break;
            }
        }
        LOGGER.info(
                "[ContextPack] Context pack generated mode={} candidateChunkCount={} includedChunkCount={} estimatedTokenCount={} truncated={} durationMs={}",
                retrievalResult.mode().value(),
                candidateChunkCount,
                selection.chunks().size(),
                estimatedTokenCount,
                selection.truncated(),
                (System.nanoTime() - startedAt) / 1_000_000L
        );
        return new ContextPackResult(
                retrievalResult.query(),
                retrievalResult.limit(),
                retrievalResult.mode(),
                candidateChunkCount,
                selection.chunks().size(),
                estimatedTokenCount,
                selection.truncated(),
                markdown,
                selection.chunks()
        );
    }

    private Optional<ContextPackChunk> toNormalizedContextPackChunk(RetrievedChunk chunk) {
        String normalizedRepositoryRoot = normalizePath(chunk.repositoryRoot());
        String normalizedProfile = normalizeScopeValue(chunk.profile());
        String normalizedPath = normalizePath(chunk.path());
        String normalizedContent = normalizeContent(chunk.content());
        double score = normalizeScore(chunk.score());

        if (
                normalizedRepositoryRoot.isBlank()
                        || normalizedProfile.isBlank()
                        || normalizedPath.isBlank()
                        || normalizedContent.isBlank()
                        || chunk.chunkIndex() < 0
                        || chunk.startLine() < 1
                        || chunk.endLine() < chunk.startLine()
                        || !Double.isFinite(score)
        ) {
            LOGGER.debug(
                    "Suppressed invalid context-pack candidate path={} chunkIndex={}",
                    chunk.path(),
                    chunk.chunkIndex()
            );
            return Optional.empty();
        }

        return Optional.of(new ContextPackChunk(
                normalizedRepositoryRoot,
                normalizedProfile,
                normalizedPath,
                chunk.chunkIndex(),
                chunk.startLine(),
                chunk.endLine(),
                score,
                normalizedContent
        ));
    }

    private String toMarkdown(
            String query,
            RetrievalMode mode,
            String repositoryRoot,
            String profile,
            List<ContextPackChunk> chunks,
            boolean truncated,
            int estimatedTokenCount
    ) {
        StringBuilder markdown = new StringBuilder();
        markdown.append("# Context Pack\n\n");
        markdown.append("Query: ").append(codeSpan(query)).append("\n");
        markdown.append("Mode: ").append(codeSpan(mode.value())).append("\n");
        markdown.append("Repository: ").append(codeSpan(displayScopeValue(repositoryRoot))).append("\n");
        markdown.append("Profile: ").append(codeSpan(displayScopeValue(profile))).append("\n");
        markdown.append("Chunks: ").append(codeSpan(String.valueOf(chunks.size()))).append("\n");
        markdown.append("Tokens: ").append(codeSpan(String.valueOf(estimatedTokenCount))).append("\n");
        markdown.append("Truncated: ").append(codeSpan(String.valueOf(truncated))).append("\n\n");

        if (chunks.isEmpty()) {
            markdown.append("No matching chunks included.\n");
            return markdown.toString();
        }

        Map<FileGroupKey, List<ContextPackChunk>> groupedChunks = groupChunksByFile(chunks);
        Set<String> ambiguousPaths = ambiguousPaths(groupedChunks.keySet());
        markdown.append("Files: `").append(groupedChunks.size()).append("`\n\n");
        LOGGER.debug(
                "Rendering context pack groupedFileCount={} chunkCount={}",
                groupedChunks.size(),
                chunks.size()
        );

        for (Map.Entry<FileGroupKey, List<ContextPackChunk>> fileEntry : groupedChunks.entrySet()) {
            FileGroupKey fileGroup = fileEntry.getKey();
            markdown.append("## File: ").append(codeSpan(fileGroup.path()));
            if (ambiguousPaths.contains(fileGroup.path())) {
                markdown.append(" (")
                        .append(codeSpan(fileGroup.repositoryRoot()))
                        .append(", ")
                        .append(codeSpan(fileGroup.profile()))
                        .append(")");
            }
            markdown.append("\n\n");
            for (ContextPackChunk chunk : fileEntry.getValue()) {
                String content = normalizeContent(chunk.content());
                String fence = fenceForContent(content);
                markdown.append("### Chunk ")
                        .append(chunk.chunkIndex())
                        .append(" (lines ")
                        .append(chunk.startLine())
                        .append("-")
                        .append(chunk.endLine())
                        .append(")\n\n");
                markdown.append(fence).append(languageForPath(chunk.path())).append("\n");
                markdown.append(content);
                markdown.append("\n").append(fence).append("\n\n");
            }
        }

        return withoutTrailingBlankLine(markdown.toString());
    }

    private ChunkSelection selectChunks(
            String query,
            RetrievalMode mode,
            String repositoryRoot,
            String profile,
            List<ContextPackChunk> candidates
    ) {
        List<ContextPackChunk> selected = new ArrayList<>();
        int maxEstimatedTokens = contextPackProperties.getMaxEstimatedTokens();
        boolean truncated = false;

        for (ContextPackChunk candidate : candidates) {
            List<ContextPackChunk> trial = new ArrayList<>(selected);
            trial.add(candidate);
            int estimatedTokens = estimateMarkdownTokens(
                    query,
                    mode,
                    repositoryRoot,
                    profile,
                    trial,
                    candidates.size() > trial.size()
            );
            if (estimatedTokens > maxEstimatedTokens) {
                truncated = true;
                LOGGER.debug(
                        "Skipped context-pack chunk due to token budget path={} chunkIndex={} estimatedTokens={} maxEstimatedTokens={}",
                        candidate.path(),
                        candidate.chunkIndex(),
                        estimatedTokens,
                        maxEstimatedTokens
                );
                continue;
            }

            selected.add(candidate);
            LOGGER.debug(
                    "Selected context-pack chunk path={} chunkIndex={} estimatedTokens={} maxEstimatedTokens={}",
                    candidate.path(),
                    candidate.chunkIndex(),
                    estimatedTokens,
                    maxEstimatedTokens
            );
        }

        if (selected.size() < candidates.size()) {
            truncated = true;
        }

        int estimatedTokenCount = estimateMarkdownTokens(
                query,
                mode,
                repositoryRoot,
                profile,
                selected,
                truncated
        );
        LOGGER.debug(
                "Built context pack includedChunkCount={} candidateChunkCount={} skippedChunkCount={} estimatedTokenCount={} truncated={}",
                selected.size(),
                candidates.size(),
                candidates.size() - selected.size(),
                estimatedTokenCount,
                truncated
        );
        return new ChunkSelection(List.copyOf(selected), truncated, estimatedTokenCount);
    }

    private int estimateMarkdownTokens(
            String query,
            RetrievalMode mode,
            String repositoryRoot,
            String profile,
            List<ContextPackChunk> chunks,
            boolean truncated
    ) {
        int estimatedTokenCount = TOKEN_SELECTION_ESTIMATE_PLACEHOLDER;
        for (int attempt = 0; attempt < 3; attempt++) {
            String markdown = toMarkdown(query, mode, repositoryRoot, profile, chunks, truncated, estimatedTokenCount);
            int nextEstimate = estimateTokens(markdown);
            if (nextEstimate == estimatedTokenCount) {
                return nextEstimate;
            }
            estimatedTokenCount = nextEstimate;
        }
        return estimatedTokenCount;
    }

    private Map<FileGroupKey, List<ContextPackChunk>> groupChunksByFile(List<ContextPackChunk> chunks) {
        Map<FileGroupKey, List<ContextPackChunk>> grouped = new LinkedHashMap<>();
        for (ContextPackChunk chunk : chunks) {
            grouped.computeIfAbsent(new FileGroupKey(chunk.repositoryRoot(), chunk.profile(), chunk.path()),
                    ignored -> new ArrayList<>()).add(chunk);
        }
        grouped.replaceAll((ignored, fileChunks) -> List.copyOf(fileChunks));
        return grouped;
    }

    private Set<String> ambiguousPaths(Set<FileGroupKey> fileGroups) {
        Set<String> seenPaths = new HashSet<>();
        Set<String> ambiguousPaths = new HashSet<>();
        for (FileGroupKey fileGroup : fileGroups) {
            if (!seenPaths.add(fileGroup.path())) {
                ambiguousPaths.add(fileGroup.path());
            }
        }
        return ambiguousPaths;
    }

    private int compareChunksForContextPack(ContextPackChunk left, ContextPackChunk right) {
        return Comparator.comparingDouble(ContextPackChunk::score).reversed()
                .thenComparing(ContextPackChunk::repositoryRoot, Comparator.nullsFirst(String::compareTo))
                .thenComparing(ContextPackChunk::profile, Comparator.nullsFirst(String::compareTo))
                .thenComparing(ContextPackChunk::path, Comparator.nullsFirst(String::compareTo))
                .thenComparingInt(ContextPackChunk::chunkIndex)
                .thenComparingInt(ContextPackChunk::startLine)
                .thenComparingInt(ContextPackChunk::endLine)
                .compare(left, right);
    }

    private int estimateTokens(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return Math.max(1, (int) Math.ceil(text.length() / (double) TOKEN_CHARS));
    }

    private String withoutTrailingBlankLine(String markdown) {
        if (markdown.endsWith("\n\n")) {
            return markdown.substring(0, markdown.length() - 1);
        }
        return markdown;
    }

    private String normalizeContent(String content) {
        if (content == null || content.isBlank()) {
            return "";
        }
        return content.replace("\r\n", "\n").replace('\r', '\n').stripTrailing();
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

    private double normalizeScore(double score) {
        if (!Double.isFinite(score) || score < 0.0) {
            return 0.0;
        }
        return score;
    }

    private String displayScopeValue(String value) {
        String normalized = normalizeScopeValue(value);
        return normalized.isBlank() ? "unscoped" : normalized;
    }

    private String codeSpan(String value) {
        String content = value == null ? "" : value;
        String delimiter = "`".repeat(longestBacktickRun(content) + 1);
        if (content.startsWith("`") || content.endsWith("`")) {
            return delimiter + " " + content + " " + delimiter;
        }
        return delimiter + content + delimiter;
    }

    private String fenceForContent(String content) {
        return "`".repeat(Math.max(3, longestBacktickRun(content) + 1));
    }

    private int longestBacktickRun(String value) {
        if (value == null || value.isEmpty()) {
            return 0;
        }
        int longest = 0;
        int current = 0;
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) == '`') {
                current++;
                longest = Math.max(longest, current);
            } else {
                current = 0;
            }
        }
        return longest;
    }

    private String normalizedDuplicateKey(String content) {
        return normalizeContent(content).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    private List<ContextPackChunk> suppressDuplicateChunks(List<ContextPackChunk> chunks) {
        List<ContextPackChunk> uniqueChunks = new ArrayList<>();
        Set<String> seenContent = new HashSet<>();
        Set<FileChunkKey> seenFileChunks = new HashSet<>();
        for (ContextPackChunk chunk : chunks) {
            FileChunkKey fileChunkKey = new FileChunkKey(
                    chunk.repositoryRoot(),
                    chunk.profile(),
                    chunk.path(),
                    chunk.chunkIndex()
            );
            if (!seenFileChunks.add(fileChunkKey)) {
                LOGGER.debug(
                        "Suppressed duplicate context-pack file chunk path={} chunkIndex={}",
                        chunk.path(),
                        chunk.chunkIndex()
                );
                continue;
            }
            String duplicateKey = normalizedDuplicateKey(chunk.content());
            if (duplicateKey.isBlank()) {
                continue;
            }
            if (!seenContent.add(duplicateKey)) {
                LOGGER.debug(
                        "Suppressed duplicate context-pack chunk path={} chunkIndex={}",
                        chunk.path(),
                        chunk.chunkIndex()
                );
                continue;
            }
            uniqueChunks.add(chunk);
        }
        return List.copyOf(uniqueChunks);
    }

    private String languageForPath(String path) {
        String normalizedPath = path == null ? "" : path.toLowerCase(Locale.ROOT);
        if (normalizedPath.endsWith(".java")) {
            return "java";
        }
        if (normalizedPath.endsWith(".md") || normalizedPath.endsWith(".markdown")) {
            return "markdown";
        }
        if (normalizedPath.endsWith(".xml")) {
            return "xml";
        }
        if (normalizedPath.endsWith(".yml") || normalizedPath.endsWith(".yaml")) {
            return "yaml";
        }
        if (normalizedPath.endsWith(".json")) {
            return "json";
        }
        if (normalizedPath.endsWith(".js")) {
            return "javascript";
        }
        if (normalizedPath.endsWith(".ts")) {
            return "typescript";
        }
        if (normalizedPath.endsWith(".html")) {
            return "html";
        }
        if (normalizedPath.endsWith(".css")) {
            return "css";
        }
        return "text";
    }

    private record ChunkSelection(
            List<ContextPackChunk> chunks,
            boolean truncated,
            int estimatedTokenCount
    ) {
    }

    private record FileGroupKey(String repositoryRoot, String profile, String path) {
    }

    private record FileChunkKey(String repositoryRoot, String profile, String path, int chunkIndex) {
    }

}
