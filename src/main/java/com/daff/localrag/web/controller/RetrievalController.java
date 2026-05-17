package com.daff.localrag.web.controller;

import com.daff.localrag.retrieval.RetrievalResult;
import com.daff.localrag.retrieval.RetrievalService;
import com.daff.localrag.retrieval.RetrievedChunk;
import com.daff.localrag.scanner.ScanProfile;
import com.daff.localrag.web.RepositoryPathResolver;
import com.daff.localrag.web.request.RetrievalRequest;
import com.daff.localrag.web.response.RetrievalResponse;
import com.daff.localrag.web.response.RetrievedChunkResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class RetrievalController {

    private final RetrievalService retrievalService;
    private final RepositoryPathResolver repositoryPathResolver;

    @PostMapping("/api/retrieve")
    public RetrievalResponse retrieve(@Valid @RequestBody RetrievalRequest request) {
        Scope scope = resolveScope(request.repoPath(), request.profile());
        RetrievalResult result = scope.hasScope()
                ? retrievalService.retrieve(
                        request.query(),
                        request.limit(),
                        request.mode(),
                        scope.repositoryRoot(),
                        scope.profile()
                )
                : retrievalService.retrieve(request.query(), request.limit(), request.mode());
        List<RetrievedChunkResponse> chunks = result.chunks().stream()
                .map(this::toResponse)
                .toList();

        return new RetrievalResponse(
                result.query(),
                result.limit(),
                result.mode().value(),
                scope.repositoryRoot(),
                scope.profile(),
                result.resultsCount(),
                chunks
        );
    }

    private RetrievedChunkResponse toResponse(RetrievedChunk chunk) {
        return new RetrievedChunkResponse(
                chunk.repositoryRoot(),
                chunk.profile(),
                chunk.path(),
                chunk.chunkIndex(),
                chunk.content(),
                chunk.startLine(),
                chunk.endLine(),
                chunk.charCount(),
                chunk.score(),
                chunk.keywordScore(),
                chunk.semanticScore()
        );
    }

    private Scope resolveScope(String repoPath, String profile) {
        if (!StringUtils.hasText(repoPath)) {
            if (StringUtils.hasText(profile)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "profile requires repoPath");
            }
            return Scope.global();
        }

        Path resolvedRepoPath = repositoryPathResolver.toAllowedDirectoryPath(repoPath);
        return new Scope(resolvedRepoPath.toString(), toScanProfile(profile).value());
    }

    private ScanProfile toScanProfile(String profile) {
        try {
            return StringUtils.hasText(profile) ? ScanProfile.from(profile) : ScanProfile.ALL;
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    private record Scope(String repositoryRoot, String profile) {

        private boolean hasScope() {
            return repositoryRoot != null && profile != null;
        }

        private static Scope global() {
            return new Scope(null, null);
        }
    }
}
