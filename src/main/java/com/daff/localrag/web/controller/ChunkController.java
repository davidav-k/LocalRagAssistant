package com.daff.localrag.web.controller;

import java.util.List;

import com.daff.localrag.web.request.ChunkRequest;
import com.daff.localrag.web.response.ChunkResponse;
import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.daff.localrag.chunking.ChunkingService;
import com.daff.localrag.chunking.TextChunk;

@RestController
@RequiredArgsConstructor
public class ChunkController {

    private final ChunkingService chunkingService;

    @PostMapping("/api/chunk")
    public ChunkResponse chunk(@Valid @RequestBody ChunkRequest request) {
        List<TextChunk> chunks = chunkingService.chunk(
                request.sourcePath(),
                request.content(),
                request.toOptions()
        );
        return new ChunkResponse(request.sourcePath(), chunks.size(), chunks);
    }
}
