package com.daff.localrag.web;

import com.daff.localrag.config.RepositoryProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class RepositoryPathResolver {

    private final RepositoryProperties repositoryProperties;

    public Path toAllowedDirectoryPath(String repoPath) {
        try {
            if (!StringUtils.hasText(repoPath)) {
                warnRejected("blank repository path");
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Repository path is invalid");
            }

            String normalizedInput = repoPath.trim();
            if (containsParentTraversal(normalizedInput)) {
                warnRejected("repository path traversal attempt");
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Repository path must be under allowed root");
            }
            Path rawPath = Path.of(normalizedInput);

            Path allowedRoot = toAllowedRoot();
            Path absolutePath = rawPath.toAbsolutePath().normalize();
            Path path = absolutePath.toRealPath();
            log.debug("Resolved repository path to canonical path");

            if (!isSameOrChild(path, allowedRoot)) {
                warnRejected(Files.isSymbolicLink(absolutePath)
                        ? "repository symlink escapes allowed root"
                        : "repository path outside allowed root");
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Repository path must be under allowed root");
            }

            if (!Files.isDirectory(path)) {
                warnRejected("repository path is not an existing directory");
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Repository path must point to an existing directory"
                );
            }

            rejectBlockedPath(path);

            return path;
        } catch (NoSuchFileException exception) {
            warnRejected("repository path does not exist");
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Repository path must point to an existing directory",
                    exception
            );
        } catch (InvalidPathException exception) {
            warnRejected("repository path is invalid");
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Repository path is invalid", exception);
        } catch (IllegalArgumentException exception) {
            warnRejected("repository path is invalid");
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Repository path is invalid", exception);
        } catch (IOException exception) {
            warnRejected("repository path canonicalization failed");
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Repository path is invalid", exception);
        }
    }

    private Path toAllowedRoot() {
        String allowedRoot = repositoryProperties.getAllowedRoot();
        if (!StringUtils.hasText(allowedRoot)) {
            warnRejected("allowed repository root is not configured");
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Allowed repository root is not configured");
        }
        try {
            Path path = Path.of(allowedRoot).toAbsolutePath().normalize().toRealPath();
            log.debug("Resolved allowed repository root to canonical path");
            if (!Files.isDirectory(path)) {
                throw new ResponseStatusException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "Allowed repository root must point to an existing directory"
                );
            }
            rejectBlockedAllowedRoot(path);
            return path;
        } catch (InvalidPathException | IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Allowed repository root is invalid",
                    exception
            );
        }
    }

    private void rejectBlockedPath(Path canonicalPath) {
        for (Path blockedPath : canonicalBlockedPaths()) {
            if (isBlockedBy(canonicalPath, blockedPath)) {
                warnRejected("repository path is under a blocked sensitive path");
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Repository path is blocked");
            }
        }
    }

    private void rejectBlockedAllowedRoot(Path canonicalAllowedRoot) {
        for (Path blockedPath : canonicalBlockedPaths()) {
            if (isBlockedBy(canonicalAllowedRoot, blockedPath)) {
                throw new ResponseStatusException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "Allowed repository root is blocked"
                );
            }
        }
    }

    private List<Path> canonicalBlockedPaths() {
        List<Path> blockedPaths = new ArrayList<>();
        for (String blockedPath : repositoryProperties.getSecurity().getBlockedPaths()) {
            if (!StringUtils.hasText(blockedPath)) {
                continue;
            }
            try {
                Path path = expandHome(blockedPath.trim()).toAbsolutePath().normalize();
                if (Files.exists(path)) {
                    path = path.toRealPath();
                }
                blockedPaths.add(path);
            } catch (InvalidPathException | IOException exception) {
                log.debug(
                        "Ignoring invalid blocked repository path configuration entry value={}",
                        blockedPath,
                        exception
                );
            }
        }
        return blockedPaths;
    }

    private Path expandHome(String path) {
        if (path.equals("~")) {
            return Path.of(System.getProperty("user.home"));
        }
        if (path.length() > 2 && path.charAt(0) == '~' && isPathSeparator(path.charAt(1))) {
            return Path.of(System.getProperty("user.home")).resolve(path.substring(2));
        }
        return Path.of(path);
    }

    private boolean isPathSeparator(char character) {
        return character == '/' || character == '\\';
    }

    private boolean isSameOrChild(Path path, Path root) {
        return path.equals(root) || path.startsWith(root);
    }

    private boolean isBlockedBy(Path path, Path blockedPath) {
        if (blockedPath.getParent() == null) {
            return path.equals(blockedPath);
        }
        return isSameOrChild(path, blockedPath);
    }

    private boolean containsParentTraversal(String input) {
        String candidate = input;
        for (int attempt = 0; attempt < 3; attempt++) {
            if (containsParentTraversalSegment(candidate)) {
                return true;
            }
            String decoded = URLDecoder.decode(candidate, StandardCharsets.UTF_8);
            if (decoded.equals(candidate)) {
                return false;
            }
            candidate = decoded;
        }
        return containsParentTraversalSegment(candidate);
    }

    private boolean containsParentTraversalSegment(String input) {
        for (String segment : input.split("[/\\\\]+")) {
            if ("..".equals(segment.trim())) {
                return true;
            }
        }
        return false;
    }

    private void warnRejected(String reason) {
        log.warn("[Security] Rejected repository path: {}", reason);
    }
}
