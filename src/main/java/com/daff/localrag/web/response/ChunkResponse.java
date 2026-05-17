package com.daff.localrag.web.response;

import java.util.List;

import com.daff.localrag.chunking.TextChunk;

public record ChunkResponse(
        String sourcePath,
        int chunksCount,
        List<TextChunk> chunks
) {
}
