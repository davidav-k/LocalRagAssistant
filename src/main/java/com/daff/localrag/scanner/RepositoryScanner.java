package com.daff.localrag.scanner;

import com.daff.localrag.web.response.ScanResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

@Service
@Slf4j
public class RepositoryScanner {

    private final RepositoryFileFilter repositoryFileFilter;

    public RepositoryScanner(RepositoryFileFilter repositoryFileFilter) {
        this.repositoryFileFilter = repositoryFileFilter;
    }

    public ScanResponse scan(Path repoPath, ScanProfile profile) throws IOException {
        Path canonicalRepoPath = repoPath.toRealPath();
        AtomicInteger filesFound = new AtomicInteger();
        AtomicInteger filesAccepted = new AtomicInteger();
        AtomicInteger filesIgnored = new AtomicInteger();

        Files.walkFileTree(canonicalRepoPath, new FileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (attrs.isSymbolicLink()) {
                    log.debug("Skipping symbolic-link directory during repository scan");
                    return FileVisitResult.SKIP_SUBTREE;
                }
                if (!dir.equals(canonicalRepoPath) && repositoryFileFilter.shouldSkipDirectory(dir)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (attrs.isSymbolicLink()) {
                    log.debug("Skipping symbolic-link file during repository scan");
                    return FileVisitResult.CONTINUE;
                }
                if (attrs.isRegularFile()) {
                    filesFound.incrementAndGet();
                    Path relativeFile = canonicalRepoPath.relativize(file);
                    if (repositoryFileFilter.isAcceptedFile(relativeFile, profile, attrs.size())) {
                        filesAccepted.incrementAndGet();
                    } else {
                        filesIgnored.incrementAndGet();
                    }
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exc) {
                log.debug("Skipping unreadable repository path during scan path={}", file, exc);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) {
                if (exc != null) {
                    log.debug("Skipping unreadable repository directory during scan path={}", dir, exc);
                }
                return FileVisitResult.CONTINUE;
            }
        });

        return new ScanResponse(
            canonicalRepoPath.toString(),
            filesFound.get(),
            filesAccepted.get(),
            filesIgnored.get()
        );
    }

    public List<Path> scanAndCollectFiles(Path repoPath, ScanProfile profile) throws IOException {
        List<Path> acceptedFiles = new ArrayList<>();

        scanAcceptedFiles(repoPath, profile, acceptedFiles::add);
        return acceptedFiles;
    }

    public int  scanAcceptedFiles(Path repoPath, ScanProfile profile, AcceptedFileConsumer acceptedFileConsumer) throws IOException {
        if (acceptedFileConsumer == null) {
            throw new IllegalArgumentException("acceptedFileConsumer must not be null");
        }

        Path canonicalRepoPath = repoPath.toRealPath();
        Path normalizedRoot = canonicalRepoPath.toAbsolutePath().normalize();
        AtomicInteger acceptedFiles = new AtomicInteger();
        scanAcceptedDirectory(canonicalRepoPath, normalizedRoot, profile, acceptedFileConsumer, acceptedFiles);
        return acceptedFiles.get();
    }

    private void scanAcceptedDirectory(
            Path directory,
            Path normalizedRoot,
            ScanProfile profile,
            AcceptedFileConsumer acceptedFileConsumer,
            AtomicInteger acceptedFiles
    ) throws IOException {
        Deque<Path> pathsToVisit = new ArrayDeque<>();
        pathsToVisit.push(directory);

        while (!pathsToVisit.isEmpty()) {
            Path path = pathsToVisit.pop();
            BasicFileAttributes attrs;
            try {
                attrs = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            } catch (IOException exception) {
                if (path.equals(directory)) {
                    log.debug("Aborting repository scan after failed root attribute read path={}", path, exception);
                    throw exception;
                }
                log.debug("Skipping repository path after failed attribute read path={}", path, exception);
                continue;
            }

            if (attrs.isSymbolicLink()) {
                log.debug("Skipping symbolic link during repository scan");
                continue;
            }

            if (attrs.isDirectory()) {
                if (!isInsideScanRoot(normalizedRoot, path)) {
                    log.warn("[Security] Skipping repository directory outside scan root");
                    continue;
                }
                if (!path.equals(directory) && repositoryFileFilter.shouldSkipDirectory(path)) {
                    continue;
                }

                pushChildrenInReversePathOrder(path, pathsToVisit);
            } else if (attrs.isRegularFile() && isInsideScanRoot(normalizedRoot, path)) {
                Path relativePath = relativizeFromNormalizedRoot(normalizedRoot, path);
                if (repositoryFileFilter.isAcceptedFile(relativePath, profile, attrs.size())) {
                    acceptedFiles.incrementAndGet();
                    acceptedFileConsumer.accept(path);
                }
            }
        }
    }

    private boolean isInsideScanRoot(Path normalizedRoot, Path path) {
        Path normalizedPath = path.toAbsolutePath().normalize();
        return normalizedPath.equals(normalizedRoot) || normalizedPath.startsWith(normalizedRoot);
    }

    private Path relativizeFromNormalizedRoot(Path normalizedRoot, Path path) {
        return normalizedRoot.relativize(path.toAbsolutePath().normalize());
    }

    private void pushChildrenInReversePathOrder(Path directory, Deque<Path> pathsToVisit) throws IOException {
        List<Path> sortedChildren;
        try (Stream<Path> children = Files.list(directory)) {
            sortedChildren = children
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .toList();
        } catch (IOException exception) {
            log.debug("Skipping unreadable repository directory during scan path={}", directory, exception);
            return;
        }

        for (int index = sortedChildren.size() - 1; index >= 0; index--) {
            pathsToVisit.push(sortedChildren.get(index));
        }
    }

    @FunctionalInterface
    public interface AcceptedFileConsumer {
        void accept(Path file) throws IOException;
    }
}
