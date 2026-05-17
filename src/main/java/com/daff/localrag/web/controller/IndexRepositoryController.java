package com.daff.localrag.web.controller;

import com.daff.localrag.indexing.RepositoryIndexingService;
import com.daff.localrag.indexing.RepositoryIndexingSummary;
import com.daff.localrag.scanner.ScanProfile;
import com.daff.localrag.web.RepositoryPathResolver;
import com.daff.localrag.web.request.IndexRepositoryRequest;
import com.daff.localrag.web.response.IndexRepositoryResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Path;

@RestController
@RequiredArgsConstructor
public class IndexRepositoryController {

    private final RepositoryIndexingService repositoryIndexingService;
    private final RepositoryPathResolver repositoryPathResolver;

    @PostMapping("/api/index-repo")
    public IndexRepositoryResponse indexRepository(@Valid @RequestBody IndexRepositoryRequest request) {
        ScanProfile profile = toScanProfile(request.profile());
        Path repoPath = repositoryPathResolver.toAllowedDirectoryPath(request.repoPath());

        try {
            RepositoryIndexingSummary result = repositoryIndexingService.indexRepository(repoPath, profile);
            return new IndexRepositoryResponse(
                    result.repositoryRoot(),
                    result.profile(),
                    result.scannedFiles(),
                    result.indexedFiles(),
                    result.updatedFiles(),
                    result.unchangedFiles(),
                    result.deletedFiles(),
                    result.skippedFiles(),
                    result.totalChunks(),
                    result.totalEmbeddings(),
                    result.batchCount(),
                    result.cleanupDurationMs(),
                    result.durationMs()
            );
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to index repository",
                    exception
            );
        }
    }

    private ScanProfile toScanProfile(String profile) {
        try {
            return ScanProfile.from(profile);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }
}
