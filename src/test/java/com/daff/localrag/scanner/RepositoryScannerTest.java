package com.daff.localrag.scanner;

import com.daff.localrag.config.RepositoryProperties;
import com.daff.localrag.web.response.ScanResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class RepositoryScannerTest {

    @TempDir
    Path tempDir;

    private final RepositoryScanner scanner = new RepositoryScanner(new RepositoryFileFilter(repositoryProperties()));

    @Test
    void scansAcceptedFilesInDeterministicPathOrderWithoutCollectingInScanner() throws Exception {
        Path repo = tempDir.resolve("repo");
        Files.createDirectories(repo.resolve("b"));
        Files.createDirectories(repo.resolve("a"));
        Files.writeString(repo.resolve("b/B.java"), "class B {}\n");
        Files.writeString(repo.resolve("a/C.java"), "class C {}\n");
        Files.writeString(repo.resolve("a/A.java"), "class A {}\n");
        Files.writeString(repo.resolve("a/ignored.log"), "ignored\n");

        List<String> visitedPaths = new ArrayList<>();
        Path canonicalRepo = repo.toRealPath();
        int acceptedFiles = scanner.scanAcceptedFiles(repo, ScanProfile.BACKEND, file ->
                visitedPaths.add(canonicalRepo.relativize(file).toString().replace('\\', '/'))
        );

        assertThat(acceptedFiles).isEqualTo(3);
        assertThat(visitedPaths).containsExactly("a/A.java", "a/C.java", "b/B.java");
    }

    @Test
    void testsProfileUsesRepositoryRelativePathSegments() throws Exception {
        Path repo = tempDir.resolve("tests-parent").resolve("repo");
        Files.createDirectories(repo.resolve("src/main/java"));
        Files.createDirectories(repo.resolve("src/test/java"));
        Files.writeString(repo.resolve("src/main/java/App.java"), "class App {}\n");
        Files.writeString(repo.resolve("src/test/java/AppTest.java"), "class AppTest {}\n");

        List<String> visitedPaths = new ArrayList<>();
        Path canonicalRepo = repo.toRealPath();
        int acceptedFiles = scanner.scanAcceptedFiles(repo, ScanProfile.TESTS, file ->
                visitedPaths.add(canonicalRepo.relativize(file).toString().replace('\\', '/'))
        );
        ScanResponse scanResponse = scanner.scan(repo, ScanProfile.TESTS);

        assertThat(acceptedFiles).isEqualTo(1);
        assertThat(visitedPaths).containsExactly("src/test/java/AppTest.java");
        assertThat(scanResponse.filesFound()).isEqualTo(2);
        assertThat(scanResponse.filesAccepted()).isEqualTo(1);
        assertThat(scanResponse.filesIgnored()).isEqualTo(1);
    }

    @Test
    void scanAcceptedFilesDoesNotFollowDirectorySymlinksOutsideRepository() throws Exception {
        Path repo = tempDir.resolve("repo");
        Path external = tempDir.resolve("external");
        Files.createDirectories(repo);
        Files.createDirectories(external);
        Files.writeString(repo.resolve("App.java"), "class App {}\n");
        Files.writeString(external.resolve("Secret.java"), "class Secret {}\n");
        Path symlink = repo.resolve("linked-external");
        try {
            Files.createSymbolicLink(symlink, external);
        } catch (IOException | UnsupportedOperationException | SecurityException exception) {
            assumeTrue(false, "symbolic links are not available in this environment");
        }

        List<String> visitedPaths = new ArrayList<>();
        Path canonicalRepo = repo.toRealPath();
        int acceptedFiles = scanner.scanAcceptedFiles(repo, ScanProfile.BACKEND, file ->
                visitedPaths.add(canonicalRepo.relativize(file).toString().replace('\\', '/'))
        );

        assertThat(Files.isSymbolicLink(symlink)).isTrue();
        assertThat(Files.isDirectory(symlink, LinkOption.NOFOLLOW_LINKS)).isFalse();
        assertThat(acceptedFiles).isEqualTo(1);
        assertThat(visitedPaths).containsExactly("App.java");
    }

    @Test
    void scanAcceptedFilesSkipsBrokenSymlinksSafely() throws Exception {
        Path repo = tempDir.resolve("repo");
        Files.createDirectories(repo);
        Files.writeString(repo.resolve("App.java"), "class App {}\n");
        Path brokenSymlink = repo.resolve("broken-link");
        try {
            Files.createSymbolicLink(brokenSymlink, repo.resolve("missing-target"));
        } catch (IOException | UnsupportedOperationException | SecurityException exception) {
            assumeTrue(false, "symbolic links are not available in this environment");
        }

        List<String> visitedPaths = new ArrayList<>();
        Path canonicalRepo = repo.toRealPath();
        int acceptedFiles = scanner.scanAcceptedFiles(repo, ScanProfile.BACKEND, file ->
                visitedPaths.add(canonicalRepo.relativize(file).toString().replace('\\', '/'))
        );

        assertThat(Files.isSymbolicLink(brokenSymlink)).isTrue();
        assertThat(acceptedFiles).isEqualTo(1);
        assertThat(visitedPaths).containsExactly("App.java");
    }

    @Test
    void scanAcceptedFilesSkipsUnreadableDirectoriesWhenPossible() throws Exception {
        assumeTrue(Files.getFileStore(tempDir).supportsFileAttributeView("posix"));
        Path repo = tempDir.resolve("repo");
        Path readable = Files.createDirectories(repo.resolve("readable"));
        Path unreadable = Files.createDirectories(repo.resolve("unreadable"));
        Files.writeString(readable.resolve("App.java"), "class App {}\n");
        Files.writeString(unreadable.resolve("Secret.java"), "class Secret {}\n");
        Set<PosixFilePermission> originalPermissions = Files.getPosixFilePermissions(unreadable);

        try {
            Files.setPosixFilePermissions(unreadable, EnumSet.noneOf(PosixFilePermission.class));

            List<String> visitedPaths = new ArrayList<>();
            Path canonicalRepo = repo.toRealPath();
            int acceptedFiles = scanner.scanAcceptedFiles(repo, ScanProfile.BACKEND, file ->
                    visitedPaths.add(canonicalRepo.relativize(file).toString().replace('\\', '/'))
            );

            assertThat(acceptedFiles).isEqualTo(1);
            assertThat(visitedPaths).containsExactly("readable/App.java");
        } finally {
            Files.setPosixFilePermissions(unreadable, originalPermissions);
        }
    }

    @Test
    void scanAcceptedFilesPropagatesMissingRootDirectory() {
        Path missingRepo = tempDir.resolve("missing-repo");

        assertThatThrownBy(() -> scanner.scanAcceptedFiles(missingRepo, ScanProfile.BACKEND, file -> {
        }))
                .isInstanceOf(IOException.class);
    }

    private static RepositoryProperties repositoryProperties() {
        RepositoryProperties properties = new RepositoryProperties();
        properties.setMaxFileSizeBytes(1_048_576);
        properties.getScanner().getBackend().setExtensions(Set.of(".java"));
        return properties;
    }
}
