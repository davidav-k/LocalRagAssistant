package com.daff.localrag.web.response;

import java.util.List;

public record ContextPackResponse(
        String query,
        int limit,
        String mode,
        String repositoryRoot,
        String profile,
        int chunksCount,
        int includedChunkCount,
        int estimatedTokenCount,
        boolean truncated,
        String markdown,
        List<ContextPackChunkResponse> chunks
) {
}
