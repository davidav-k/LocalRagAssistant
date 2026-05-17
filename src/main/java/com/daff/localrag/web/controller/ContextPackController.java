package com.daff.localrag.web.controller;

import com.daff.localrag.contextpack.ContextPackChunk;
import com.daff.localrag.contextpack.ContextPackResult;
import com.daff.localrag.contextpack.ContextPackService;
import com.daff.localrag.scanner.ScanProfile;
import com.daff.localrag.web.RepositoryPathResolver;
import com.daff.localrag.web.request.ContextPackRequest;
import com.daff.localrag.web.response.ContextPackChunkResponse;
import com.daff.localrag.web.response.ContextPackResponse;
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
public class ContextPackController {

    private final ContextPackService contextPackService;
    private final RepositoryPathResolver repositoryPathResolver;

    @PostMapping("/api/context-pack")
    public ContextPackResponse generate(@Valid @RequestBody ContextPackRequest request) {
        Scope scope = resolveScope(request.repoPath(), request.profile());
        ContextPackResult result = scope.hasScope()
                ? contextPackService.generate(
                        request.query(),
                        request.limit(),
                        request.mode(),
                        scope.repositoryRoot(),
                        scope.profile()
                )
                : contextPackService.generate(request.query(), request.limit(), request.mode());
        List<ContextPackChunkResponse> chunks = result.chunks().stream()
                .map(this::toResponse)
                .toList();

        return new ContextPackResponse(
                result.query(),
                result.limit(),
                result.mode().value(),
                scope.repositoryRoot(),
                scope.profile(),
                result.chunksCount(),
                result.includedChunkCount(),
                result.estimatedTokenCount(),
                result.truncated(),
                result.markdown(),
                chunks
        );
    }

    private ContextPackChunkResponse toResponse(ContextPackChunk chunk) {
        return new ContextPackChunkResponse(
                chunk.repositoryRoot(),
                chunk.profile(),
                chunk.path(),
                chunk.chunkIndex(),
                chunk.startLine(),
                chunk.endLine(),
                chunk.score(),
                chunk.content()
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
