package com.daff.localrag.web;

import com.daff.localrag.config.RepositoryProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class RepositoryPathResolverTest {

    @TempDir
    Path tempDir;

    @Test
    void resolvesRepositoryPathToCanonicalPathInsideAllowedRoot() throws Exception {
        Path allowedRoot = Files.createDirectory(tempDir.resolve("allowed"));
        Path repo = Files.createDirectories(allowedRoot.resolve("repo"));

        Path resolved = resolver(allowedRoot).toAllowedDirectoryPath(repo.toString());

        assertThat(resolved).isEqualTo(repo.toRealPath());
    }

    @Test
    void rejectsParentTraversalBeforeCanonicalUse() throws Exception {
        Path allowedRoot = Files.createDirectory(tempDir.resolve("allowed"));
        Path repo = Files.createDirectories(allowedRoot.resolve("repo"));
        Path traversalPath = repo.resolve("..").resolve("repo");

        assertThatThrownBy(() -> resolver(allowedRoot).toAllowedDirectoryPath(traversalPath.toString()))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.getReason()).isEqualTo("Repository path must be under allowed root");
                });
    }

    @Test
    void rejectsMixedSeparatorTraversalBeforeCanonicalUse() throws Exception {
        Path allowedRoot = Files.createDirectory(tempDir.resolve("allowed"));
        Path repo = Files.createDirectories(allowedRoot.resolve("repo"));
        String traversalPath = repo + "\\..\\repo";

        assertThatThrownBy(() -> resolver(allowedRoot).toAllowedDirectoryPath(traversalPath))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.getReason()).isEqualTo("Repository path must be under allowed root");
                });
    }

    @Test
    void rejectsEncodedTraversalBeforeCanonicalUse() throws Exception {
        Path allowedRoot = Files.createDirectory(tempDir.resolve("allowed"));
        Path repo = Files.createDirectories(allowedRoot.resolve("repo"));
        String traversalPath = repo.resolve("%2e%2e").resolve("repo").toString();

        assertThatThrownBy(() -> resolver(allowedRoot).toAllowedDirectoryPath(traversalPath))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.getReason()).isEqualTo("Repository path must be under allowed root");
                });
    }

    @Test
    void rejectsPartialPrefixPathOutsideAllowedRoot() throws Exception {
        Path allowedRoot = Files.createDirectory(tempDir.resolve("repo"));
        Path outside = Files.createDirectory(tempDir.resolve("repo-other"));

        assertThatThrownBy(() -> resolver(allowedRoot).toAllowedDirectoryPath(outside.toString()))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.getReason()).isEqualTo("Repository path must be under allowed root");
                });
    }

    @Test
    void rejectsSymlinkThatEscapesAllowedRoot() throws Exception {
        Path allowedRoot = Files.createDirectory(tempDir.resolve("allowed"));
        Path outside = Files.createDirectory(tempDir.resolve("outside"));
        Path linkedRepo = allowedRoot.resolve("linked-outside");
        try {
            Files.createSymbolicLink(linkedRepo, outside);
        } catch (IOException | UnsupportedOperationException | SecurityException exception) {
            assumeTrue(false, "symbolic links are not available in this environment");
        }

        assertThatThrownBy(() -> resolver(allowedRoot).toAllowedDirectoryPath(linkedRepo.toString()))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.getReason()).isEqualTo("Repository path must be under allowed root");
                });
    }

    @Test
    void rejectsRepositoryUnderBlockedPath() throws Exception {
        Path allowedRoot = Files.createDirectory(tempDir.resolve("allowed"));
        Path blockedRoot = Files.createDirectory(allowedRoot.resolve(".ssh"));

        RepositoryProperties properties = properties(allowedRoot);
        properties.getSecurity().setBlockedPaths(List.of(blockedRoot.toString()));
        RepositoryPathResolver resolver = new RepositoryPathResolver(properties);

        assertThatThrownBy(() -> resolver.toAllowedDirectoryPath(blockedRoot.toString()))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.getReason()).isEqualTo("Repository path is blocked");
                });
    }

    @Test
    void rejectsConfiguredBlockedPathAfterCanonicalNormalization() throws Exception {
        Path allowedRoot = Files.createDirectory(tempDir.resolve("allowed"));
        Path blockedRoot = Files.createDirectories(allowedRoot.resolve("nested").resolve("blocked"));

        RepositoryProperties properties = properties(allowedRoot);
        properties.getSecurity().setBlockedPaths(List.of(blockedRoot.resolve("..").resolve("blocked").toString()));
        RepositoryPathResolver resolver = new RepositoryPathResolver(properties);

        assertThatThrownBy(() -> resolver.toAllowedDirectoryPath(blockedRoot.toString()))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.getReason()).isEqualTo("Repository path is blocked");
                });
    }

    @Test
    void expandsBackslashHomeBlockedPathOnAnyPlatform() throws Exception {
        Path allowedRoot = Files.createDirectory(tempDir.resolve("allowed"));
        Path blockedRoot = Files.createDirectory(allowedRoot.resolve(".ssh"));
        String originalUserHome = System.getProperty("user.home");
        System.setProperty("user.home", allowedRoot.toString());
        try {
            RepositoryProperties properties = properties(allowedRoot);
            properties.getSecurity().setBlockedPaths(List.of("~\\.ssh"));
            RepositoryPathResolver resolver = new RepositoryPathResolver(properties);

            assertThatThrownBy(() -> resolver.toAllowedDirectoryPath(blockedRoot.toString()))
                    .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                        assertThat(exception.getReason()).isEqualTo("Repository path is blocked");
                    });
        } finally {
            System.setProperty("user.home", originalUserHome);
        }
    }

    @Test
    void rejectsBlockedAllowedRoot() throws Exception {
        Path allowedRoot = Files.createDirectory(tempDir.resolve("blocked-root"));

        RepositoryProperties properties = properties(allowedRoot);
        properties.getSecurity().setBlockedPaths(List.of(allowedRoot.toString()));
        RepositoryPathResolver resolver = new RepositoryPathResolver(properties);

        assertThatThrownBy(() -> resolver.toAllowedDirectoryPath(allowedRoot.toString()))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
                    assertThat(exception.getReason()).isEqualTo("Allowed repository root is blocked");
                });
    }

    private RepositoryPathResolver resolver(Path allowedRoot) {
        return new RepositoryPathResolver(properties(allowedRoot));
    }

    private RepositoryProperties properties(Path allowedRoot) {
        RepositoryProperties properties = new RepositoryProperties();
        properties.setAllowedRoot(allowedRoot.toString());
        return properties;
    }
}
