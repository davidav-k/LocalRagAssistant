package com.daff.localrag.integration;

import com.daff.localrag.scanner.RepositoryScanner;
import com.daff.localrag.scanner.ScanProfile;
import com.daff.localrag.web.RepositoryPathResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static com.daff.localrag.testsupport.RepositoryFixture.createRepository;
import static com.daff.localrag.testsupport.RepositoryFixture.writeFile;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@SpringBootTest(properties = "app.repository.max-file-size-bytes=32")
class FilesystemSecurityIntegrationTest {

    @TempDir
    static Path allowedRoot;

    @Autowired
    private RepositoryPathResolver repositoryPathResolver;

    @Autowired
    private RepositoryScanner repositoryScanner;

    @DynamicPropertySource
    static void repositoryProperties(DynamicPropertyRegistry registry) {
        registry.add("app.repository.allowed-root", () -> allowedRoot.toString());
        registry.add("app.repository.security.blocked-paths[0]", () -> allowedRoot.resolve("blocked").toString());
    }

    @Test
    void resolvesOnlyCanonicalDirectoriesInsideAllowedRoot() throws Exception {
        Path repo = createRepository(allowedRoot, "repo");

        Path resolved = repositoryPathResolver.toAllowedDirectoryPath(repo.resolve(".").toString());

        assertThat(resolved).isEqualTo(repo.toRealPath());
    }

    @Test
    void rejectsPathTraversalOutsideAllowedRoot() throws Exception {
        Path outsideRoot = Files.createTempDirectory(allowedRoot.getParent(), "outside-root-");
        Path outsideRepo = Files.createDirectory(outsideRoot.resolve("repo"));
        Path traversal = allowedRoot.resolve("..").resolve(outsideRoot.getFileName()).resolve(outsideRepo.getFileName());

        assertThatThrownBy(() -> repositoryPathResolver.toAllowedDirectoryPath(traversal.toString()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Repository path must be under allowed root");
    }

    @Test
    void rejectsEncodedTraversalAttempt() throws Exception {
        Path repo = createRepository(allowedRoot, "encoded-repo");
        String traversal = repo.resolve("%2e%2e").resolve(repo.getFileName()).toString();

        assertThatThrownBy(() -> repositoryPathResolver.toAllowedDirectoryPath(traversal))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Repository path must be under allowed root");
    }

    @Test
    void rejectsConfiguredBlockedSensitivePath() throws Exception {
        Path blockedRepo = createRepository(allowedRoot, "blocked");

        assertThatThrownBy(() -> repositoryPathResolver.toAllowedDirectoryPath(blockedRepo.toString()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Repository path is blocked");
    }

    @Test
    void scannerSkipsSymlinksBrokenSymlinksAndOversizedFilesDeterministically() throws Exception {
        Path repo = createRepository(allowedRoot, "scan-safe-repo");
        Path external = createRepository(allowedRoot, "external");
        writeFile(repo, "src/A.java", "class A {}\n");
        writeFile(repo, "src/B.java", "class B {}\n");
        writeFile(repo, "src/Large.java", "class Large {}\n012345678901234567890123456789\n");
        writeFile(external, "Secret.java", "class Secret {}\n");
        createSymlinkOrSkip(repo.resolve("linked-external"), external);
        createSymlinkOrSkip(repo.resolve("broken-link"), repo.resolve("missing-target"));

        List<String> first = acceptedRelativePaths(repo);
        List<String> second = acceptedRelativePaths(repo);

        assertThat(Files.isSymbolicLink(repo.resolve("linked-external"))).isTrue();
        assertThat(Files.isSymbolicLink(repo.resolve("broken-link"))).isTrue();
        assertThat(Files.isDirectory(repo.resolve("linked-external"), LinkOption.NOFOLLOW_LINKS)).isFalse();
        assertThat(first).containsExactly("src/A.java", "src/B.java");
        assertThat(second).containsExactlyElementsOf(first);
    }

    @Test
    void scannerSkipsSensitiveHiddenFilesButKeepsUsefulHiddenProjectDirectories() throws Exception {
        Path repo = createRepository(allowedRoot, "hidden-file-repo");
        writeFile(repo, ".env", "SECRET=value\n");
        writeFile(repo, ".npmrc", "//registry.example/:_authToken=secret\n");
        writeFile(repo, ".github/workflows/build.yml", "name: build\n");
        writeFile(repo, "src/App.java", "class App {}\n");

        assertThat(acceptedRelativePaths(repo))
                .containsExactly(".github/workflows/build.yml", "src/App.java");
    }

    @Test
    void scannerContinuesPastUnreadableDirectoriesWhenSupported() throws Exception {
        assumeTrue(Files.getFileStore(allowedRoot).supportsFileAttributeView("posix"));
        Path repo = createRepository(allowedRoot, "unreadable-repo");
        writeFile(repo, "readable/App.java", "class App {}\n");
        Path unreadable = Files.createDirectories(repo.resolve("unreadable"));
        writeFile(repo, "unreadable/Secret.java", "class Secret {}\n");
        Set<PosixFilePermission> originalPermissions = Files.getPosixFilePermissions(unreadable);

        try {
            Files.setPosixFilePermissions(unreadable, EnumSet.noneOf(PosixFilePermission.class));

            assertThat(acceptedRelativePaths(repo)).containsExactly("readable/App.java");
        } finally {
            Files.setPosixFilePermissions(unreadable, originalPermissions);
        }
    }

    private List<String> acceptedRelativePaths(Path repo) throws Exception {
        Path canonicalRepo = repo.toRealPath();
        List<String> paths = new ArrayList<>();
        repositoryScanner.scanAcceptedFiles(repo, ScanProfile.BACKEND, file ->
                paths.add(canonicalRepo.relativize(file).toString().replace('\\', '/'))
        );
        return paths;
    }

    private void createSymlinkOrSkip(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException | SecurityException exception) {
            assumeTrue(false, "symbolic links are not available in this environment");
        }
    }
}
