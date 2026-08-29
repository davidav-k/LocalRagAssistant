package com.daff.localrag.scanner;

import com.daff.localrag.config.RepositoryProperties;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RepositoryFileFilterTest {

    private final RepositoryProperties repositoryProperties = repositoryProperties();
    private final RepositoryFileFilter filter = new RepositoryFileFilter(repositoryProperties);

    @Test
    void allProfileAcceptsSupportedSourceAndDocsFiles() {
        assertThat(isAcceptedFile(Path.of("src/main/java/App.java"), ScanProfile.ALL)).isTrue();
        assertThat(isAcceptedFile(Path.of("src/app/App.tsx"), ScanProfile.ALL)).isTrue();
        assertThat(isAcceptedFile(Path.of("README.md"), ScanProfile.ALL)).isTrue();
        assertThat(isAcceptedFile(Path.of("debug.log"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("image.png"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("data.bin"), ScanProfile.ALL)).isFalse();
    }

    @Test
    void backendProfileAcceptsBackendFilesOnly() {
        assertThat(isAcceptedFile(Path.of("src/main/java/App.java"), ScanProfile.BACKEND)).isTrue();
        assertThat(isAcceptedFile(Path.of("src/main/kotlin/App.kt"), ScanProfile.BACKEND)).isTrue();
        assertThat(isAcceptedFile(Path.of("pom.xml"), ScanProfile.BACKEND)).isTrue();
        assertThat(isAcceptedFile(Path.of("src/main/resources/application.yml"), ScanProfile.BACKEND)).isTrue();

        assertThat(isAcceptedFile(Path.of("src/app/App.tsx"), ScanProfile.BACKEND)).isFalse();
        assertThat(isAcceptedFile(Path.of("README.md"), ScanProfile.BACKEND)).isFalse();
    }

    @Test
    void frontendProfileAcceptsFrontendFilesOnly() {
        assertThat(isAcceptedFile(Path.of("src/app/App.tsx"), ScanProfile.FRONTEND)).isTrue();
        assertThat(isAcceptedFile(Path.of("src/app/main.js"), ScanProfile.FRONTEND)).isTrue();
        assertThat(isAcceptedFile(Path.of("src/app/styles.css"), ScanProfile.FRONTEND)).isTrue();
        assertThat(isAcceptedFile(Path.of("package.json"), ScanProfile.FRONTEND)).isTrue();

        assertThat(isAcceptedFile(Path.of("src/main/java/App.java"), ScanProfile.FRONTEND)).isFalse();
        assertThat(isAcceptedFile(Path.of("README.md"), ScanProfile.FRONTEND)).isFalse();
    }

    @Test
    void docsProfileAcceptsDocumentationFilesOnly() {
        assertThat(isAcceptedFile(Path.of("README.md"), ScanProfile.DOCS)).isTrue();
        assertThat(isAcceptedFile(Path.of("docs/architecture.adoc"), ScanProfile.DOCS)).isTrue();
        assertThat(isAcceptedFile(Path.of("docs/notes.txt"), ScanProfile.DOCS)).isTrue();

        assertThat(isAcceptedFile(Path.of("src/main/java/App.java"), ScanProfile.DOCS)).isFalse();
        assertThat(isAcceptedFile(Path.of("src/app/App.tsx"), ScanProfile.DOCS)).isFalse();
    }

    @Test
    void testsProfileAcceptsTestDirectoriesAndTestFilesOnly() {
        assertThat(isAcceptedFile(Path.of("src/test/java/AppTest.java"), ScanProfile.TESTS)).isTrue();
        assertThat(isAcceptedFile(Path.of("src/__tests__/App.test.tsx"), ScanProfile.TESTS)).isTrue();
        assertThat(isAcceptedFile(Path.of("src/app/App.spec.ts"), ScanProfile.TESTS)).isTrue();

        assertThat(isAcceptedFile(Path.of("src/main/java/App.java"), ScanProfile.TESTS)).isFalse();
        assertThat(isAcceptedFile(Path.of("src/app/App.tsx"), ScanProfile.TESTS)).isFalse();
        assertThat(isAcceptedFile(Path.of("src/test/resources/output.log"), ScanProfile.TESTS)).isFalse();
    }

    @Test
    void ignoredDirectoriesRemainGlobal() {
        assertThat(filter.shouldSkipDirectory(Path.of("repo/.git"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/.idea"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/.vscode"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/target"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/build"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/dist"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/out"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/node_modules"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/infra/db/postgres-data"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/.gradle"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/.mvn"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/coverage"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/.ssh"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/.gnupg"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/.aws"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/.docker"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/.kube"))).isTrue();
        assertThat(filter.shouldSkipDirectory(Path.of("repo/src"))).isFalse();
    }

    @Test
    void binaryArchiveAndLogExtensionsAreRejectedForEveryProfile() {
        assertThat(isAcceptedFile(Path.of("src/main/java/App.class"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("target/app.jar"), ScanProfile.BACKEND)).isFalse();
        assertThat(isAcceptedFile(Path.of("archive.zip"), ScanProfile.DOCS)).isFalse();
        assertThat(isAcceptedFile(Path.of("dump.sqlite3"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("debug.log"), ScanProfile.TESTS)).isFalse();
        assertThat(isAcceptedFile(Path.of("image.png"), ScanProfile.FRONTEND)).isFalse();
        assertThat(isAcceptedFile(Path.of("video.mp4"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("tool.exe"), ScanProfile.ALL)).isFalse();
    }

    @Test
    void sensitiveFileNamesAreRejected() {
        assertThat(isAcceptedFile(Path.of(".env"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of(".env.local"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of(".npmrc"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of(".pypirc"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("credentials.json"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("secrets.yml"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("id_rsa"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("id_dsa"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("private.pem"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("private.key"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("private.crt"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("private.gpg"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("id_ed25519"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of(".netrc"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("keystore.p12"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("keystore.pfx"), ScanProfile.ALL)).isFalse();
        assertThat(isAcceptedFile(Path.of("truststore.jks"), ScanProfile.ALL)).isFalse();
    }

    @Test
    void configuredSensitiveFileNamesAreRejectedCaseInsensitively() {
        repositoryProperties.getSecurity().setBlockedFileNames(List.of("LOCAL.SECRET"));

        assertThat(isAcceptedFile(Path.of("local.secret"), ScanProfile.DOCS)).isFalse();
        assertThat(isAcceptedFile(Path.of("LOCAL.SECRET"), ScanProfile.DOCS)).isFalse();
    }

    @Test
    void nullConfiguredSensitiveFileNamesAreIgnored() {
        repositoryProperties.getSecurity().setBlockedFileNames(null);
        assertThat(isAcceptedFile(Path.of("README.md"), ScanProfile.DOCS)).isTrue();

        repositoryProperties.getSecurity().setBlockedFileNames(java.util.Arrays.asList(null, " ", "LOCAL.SECRET"));
        assertThat(isAcceptedFile(Path.of("README.md"), ScanProfile.DOCS)).isTrue();
        assertThat(isAcceptedFile(Path.of("local.secret"), ScanProfile.DOCS)).isFalse();
    }

    @Test
    void nonSensitiveDotPrefixedFilesAreNotSpecialCasedAsSecrets() {
        assertThat(isAcceptedFile(Path.of(".github/workflows/build.yml"), ScanProfile.BACKEND)).isTrue();
    }

    @Test
    void filesAboveConfiguredMaxSizeAreRejected() {
        repositoryProperties.setMaxFileSizeBytes(10);

        assertThat(isAcceptedFile(Path.of("README.md"), ScanProfile.ALL, 10)).isTrue();
        assertThat(isAcceptedFile(Path.of("README.md"), ScanProfile.ALL, 11)).isFalse();
    }

    private boolean isAcceptedFile(Path path, ScanProfile profile) {
        return isAcceptedFile(path, profile, 1);
    }

    private boolean isAcceptedFile(Path path, ScanProfile profile, long fileSizeBytes) {
        return filter.isAcceptedFile(path, profile, fileSizeBytes);
    }

    private static RepositoryProperties repositoryProperties() {
        RepositoryProperties properties = new RepositoryProperties();
        properties.setMaxFileSizeBytes(1_048_576);
        properties.getScanner().setIgnoredDirectories(Set.of(
                ".git", ".idea", ".vscode", "target", "build", "dist", "out", "node_modules",
                "postgres-data", ".gradle", ".mvn", "coverage", ".ssh", ".gnupg", ".aws", ".docker", ".kube"
        ));
        properties.getScanner().setIgnoredExtensions(Set.of(".bin", ".class", ".exe", ".jar", ".log", ".mp4", ".png", ".sqlite3", ".zip"));
        properties.getScanner().getBackend().setExtensions(Set.of(".java", ".kt", ".kts", ".xml", ".yml", ".yaml", ".properties", ".gradle"));
        properties.getScanner().getBackend().setFileNames(Set.of("pom.xml", "build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts", "gradle.properties"));
        properties.getScanner().getFrontend().setExtensions(Set.of(".js", ".jsx", ".ts", ".tsx", ".vue", ".css", ".scss", ".sass", ".less", ".html", ".htm", ".json"));
        properties.getScanner().getFrontend().setFileNames(Set.of("package.json", "package-lock.json", "pnpm-lock.yaml", "yarn.lock", "tsconfig.json", "vite.config.js", "next.config.js"));
        properties.getScanner().getDocs().setExtensions(Set.of(".md", ".adoc", ".asciidoc", ".txt", ".rst"));
        properties.getSecurity().setBlockedFileNames(List.of(
                ".env", ".netrc", ".npmrc", ".pypirc", "credentials", "credentials.json", "secrets",
                "secrets.json", "secrets.yml", "secrets.yaml", "id_dsa", "id_ecdsa", "id_ed25519", "id_rsa", "known_hosts"
        ));
        properties.getSecurity().setSensitiveExtensions(Set.of(".asc", ".crt", ".der", ".gpg", ".jks", ".key", ".p12", ".pfx", ".pem"));
        return properties;
    }
}
