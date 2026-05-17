package com.daff.localrag.web.controller;

import com.daff.localrag.indexing.IndexingResult;
import com.daff.localrag.indexing.IndexingService;
import com.daff.localrag.web.request.IndexRequest;
import com.daff.localrag.web.response.IndexResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class IndexController {

    private final IndexingService indexingService;

    @PostMapping("/api/index")
    public IndexResponse index(@Valid @RequestBody IndexRequest request) {
        IndexingResult result = indexingService.index(request.path(), request.content());
        return new IndexResponse(
                result.path(),
                result.indexed(),
                result.chunksStored(),
                result.skipped(),
                result.unchanged()
        );
    }

}
