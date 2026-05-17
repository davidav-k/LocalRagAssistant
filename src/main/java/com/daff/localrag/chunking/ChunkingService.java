package com.daff.localrag.chunking;

import java.util.ArrayList;
import java.util.List;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Splits text content into deterministic line-based chunks.
 *
 * <p>Line numbers stored in {@link TextChunk} are 1-based and inclusive on both ends.
 * A trailing newline at the end of the content does <em>not</em> produce an extra empty line.
 */
@Slf4j
@Service
public class ChunkingService {

    public List<TextChunk> chunk(String sourcePath, String content, ChunkingOptions options) {
        if (sourcePath == null) {
            throw new IllegalArgumentException("sourcePath must not be null");
        }

        if (content == null || content.isBlank()) {
            log.debug("Skipping chunking for '{}': content is null or blank", sourcePath);
            return List.of();
        }

        validateOptions(options);

        List<String> lines = splitLines(content);
        if (lines.isEmpty()) {
            log.debug("Skipping chunking for '{}': no lines after splitting", sourcePath);
            return List.of();
        }

        log.debug("Chunking '{}': {} lines, maxChars={}, overlap={}",
                sourcePath, lines.size(), options.maxCharsPerChunk(), options.overlapChars());

        List<TextChunk> chunks = new ArrayList<>();
        int startLineIndex = 0;

        while (startLineIndex < lines.size()) {
            ChunkWindow window = buildWindow(lines, startLineIndex, options.maxCharsPerChunk());

            // startLine is 1-based inclusive.
            // endLine: window.endExclusive() is 0-based exclusive, which equals
            // the 1-based inclusive last-line number (endExclusive - 1 + 1 = endExclusive).
            chunks.add(new TextChunk(
                    sourcePath,
                    chunks.size(),
                    window.content(),
                    startLineIndex + 1,
                    window.endExclusive(),  // 0-based exclusive == 1-based inclusive last line
                    window.content().length()
            ));

            if (window.endExclusive() >= lines.size()) {
                break;
            }

            int nextStartLineIndex = findOverlapStart(
                    lines,
                    startLineIndex,
                    window.endExclusive(),
                    options.overlapChars()
            );

            startLineIndex = Math.max(nextStartLineIndex, startLineIndex + 1);
        }

        log.debug("Chunking '{}' produced {} chunk(s)", sourcePath, chunks.size());
        return chunks;
    }

    /**
     * Builds a window of lines starting at {@code startLineIndex} that fits within
     * {@code maxCharsPerChunk} characters.
     *
     * <p>If a single line exceeds {@code maxCharsPerChunk}, it is still included as a
     * standalone chunk to avoid data loss — the resulting chunk will exceed the limit
     * in that edge case.
     */
    private ChunkWindow buildWindow(List<String> lines, int startLineIndex, int maxCharsPerChunk) {
        StringBuilder builder = new StringBuilder();
        int endExclusive = startLineIndex;

        while (endExclusive < lines.size()) {
            String line = lines.get(endExclusive);
            int additionalChars = line.length();

            if (endExclusive > startLineIndex) {
                additionalChars += 1; // '\n'
            }

            if (
                    !builder.isEmpty()
                            && builder.length() + additionalChars > maxCharsPerChunk
            ) {
                break;
            }

            if (endExclusive > startLineIndex) {
                builder.append('\n');
            }

            builder.append(line);
            endExclusive++;

            if (builder.length() >= maxCharsPerChunk) {
                break;
            }
        }

        return new ChunkWindow(builder.toString(), endExclusive);
    }

    private int findOverlapStart(
            List<String> lines,
            int chunkStartLineIndex,
            int chunkEndExclusive,
            int overlapChars
    ) {
        if (overlapChars <= 0) {
            return chunkEndExclusive;
        }

        int overlapStart = chunkEndExclusive;
        int overlapLength = 0;

        while (overlapStart > chunkStartLineIndex) {
            String line = lines.get(overlapStart - 1);

            int additionalChars = line.length();

            if (overlapStart < chunkEndExclusive) {
                additionalChars += 1; // '\n'
            }

            if (overlapLength > 0 && overlapLength + additionalChars > overlapChars) {
                break;
            }

            overlapStart--;
            overlapLength += additionalChars;

            if (overlapLength >= overlapChars) {
                break;
            }
        }

        return overlapStart;
    }

    /**
     * Splits {@code content} into lines on {@code \n}, {@code \r}, or {@code \r\n}.
     *
     * <p>A trailing newline at the very end of the content does <em>not</em> produce
     * an extra empty string at the end of the list.
     */
    private List<String> splitLines(String content) {
        List<String> lines = new ArrayList<>();
        int lineStart = 0;

        for (int index = 0; index < content.length(); index++) {
            char current = content.charAt(index);

            if (current == '\n' || current == '\r') {
                lines.add(content.substring(lineStart, index));

                if (
                        current == '\r'
                                && index + 1 < content.length()
                                && content.charAt(index + 1) == '\n'
                ) {
                    index++;
                }

                lineStart = index + 1;
            }
        }

        if (lineStart < content.length()) {
            lines.add(content.substring(lineStart));
        }

        return lines;
    }

    private void validateOptions(ChunkingOptions options) {
        if (options == null) {
            throw new IllegalArgumentException("ChunkingOptions must not be null");
        }

        if (options.maxCharsPerChunk() <= 0) {
            throw new IllegalArgumentException("maxCharsPerChunk must be greater than 0");
        }

        if (options.overlapChars() < 0) {
            throw new IllegalArgumentException("overlapChars must not be negative");
        }

        if (options.overlapChars() >= options.maxCharsPerChunk()) {
            throw new IllegalArgumentException(
                    "overlapChars (%d) must be less than maxCharsPerChunk (%d)"
                            .formatted(options.overlapChars(), options.maxCharsPerChunk()));
        }
    }

    private record ChunkWindow(
            String content,
            int endExclusive
    ) {
    }
}
