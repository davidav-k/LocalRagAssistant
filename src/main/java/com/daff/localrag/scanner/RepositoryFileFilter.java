package com.daff.localrag.scanner;

import com.daff.localrag.config.RepositoryProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
@RequiredArgsConstructor
@Slf4j
public class RepositoryFileFilter {

    private static final Set<String> IGNORED_DIRECTORIES = Set.of(
        ".git",
        ".idea",
        ".vscode",
        "target",
        "build",
        "dist",
        "out",
        "node_modules",
        "postgres-data",
        ".gradle",
        ".mvn",
        "coverage",
        ".ssh",
        ".gnupg",
        ".aws",
        ".azure",
        ".docker",
        ".kube",
        ".config",
        ".local"
    );

    private static final Set<String> IGNORED_EXTENSIONS = Set.of(
        ".7z",
        ".a",
        ".avi",
        ".bak",
        ".backup",
        ".bin",
        ".bmp",
        ".bz2",
        ".log",
        ".class",
        ".dat",
        ".db",
        ".dll",
        ".dmg",
        ".doc",
        ".docx",
        ".dump",
        ".dylib",
        ".ear",
        ".exe",
        ".gif",
        ".gz",
        ".ico",
        ".iso",
        ".jar",
        ".jpeg",
        ".jpg",
        ".m4v",
        ".mov",
        ".mp3",
        ".mp4",
        ".o",
        ".obj",
        ".pdf",
        ".png",
        ".ppt",
        ".pptx",
        ".rar",
        ".so",
        ".sqlite",
        ".sqlite3",
        ".swp",
        ".tar",
        ".tgz",
        ".war",
        ".webp",
        ".xls",
        ".xlsx",
        ".xz",
        ".zip"
    );

    private static final Set<String> SENSITIVE_EXTENSIONS = Set.of(
        ".asc",
        ".crt",
        ".der",
        ".gpg",
        ".jks",
        ".key",
        ".p12",
        ".pfx",
        ".pem"
    );

    private static final Set<String> BACKEND_EXTENSIONS = Set.of(
        ".java",
        ".kt",
        ".kts",
        ".xml",
        ".yml",
        ".yaml",
        ".properties",
        ".gradle"
    );

    private static final Set<String> BACKEND_FILE_NAMES = Set.of(
        "pom.xml",
        "build.gradle",
        "build.gradle.kts",
        "settings.gradle",
        "settings.gradle.kts",
        "gradle.properties"
    );

    private static final Set<String> FRONTEND_EXTENSIONS = Set.of(
        ".js",
        ".jsx",
        ".ts",
        ".tsx",
        ".vue",
        ".css",
        ".scss",
        ".sass",
        ".less",
        ".html",
        ".htm",
        ".json"
    );

    private static final Set<String> FRONTEND_FILE_NAMES = Set.of(
        "package.json",
        "package-lock.json",
        "pnpm-lock.yaml",
        "yarn.lock",
        "tsconfig.json",
        "vite.config.js",
        "next.config.js"
    );

    private static final Set<String> DOCS_EXTENSIONS = Set.of(
        ".md",
        ".adoc",
        ".asciidoc",
        ".txt",
        ".rst"
    );

    private final RepositoryProperties repositoryProperties;
    private volatile BlockedFileNameCache blockedFileNameCache;

    public boolean shouldSkipDirectory(Path directory) {
        Path fileName = directory.getFileName();
        return fileName != null && IGNORED_DIRECTORIES.contains(normalizeFileName(fileName.toString()));
    }

    public boolean isAcceptedFile(Path file, ScanProfile profile, long fileSizeBytes) {
        Path pathFileName = file.getFileName();
        if (pathFileName == null) {
            return false;
        }
        String fileName = normalizeFileName(pathFileName.toString());
        if (fileSizeBytes > repositoryProperties.getMaxFileSizeBytes()) {
            log.debug(
                    "[Indexing] Skipping oversized repository file path={} sizeBytes={} maxFileSizeBytes={}",
                    file,
                    fileSizeBytes,
                    repositoryProperties.getMaxFileSizeBytes()
            );
            return false;
        }

        if (isSensitiveFile(fileName)) {
            return false;
        }

        if (IGNORED_EXTENSIONS.stream().anyMatch(fileName::endsWith)) {
            return false;
        }

        return switch (profile) {
            case ALL -> isSupportedFile(file);
            case BACKEND -> isBackendFile(fileName);
            case FRONTEND -> isFrontendFile(fileName);
            case DOCS -> isDocsFile(fileName);
            case TESTS -> isTestFile(file) && isSupportedFile(file);
        };
    }

    private boolean isSupportedFile(Path file) {
        String fileName = normalizeFileName(file.getFileName().toString());
        return isBackendFile(fileName) || isFrontendFile(fileName) || isDocsFile(fileName);
    }

    private boolean isBackendFile(String fileName) {
        return BACKEND_FILE_NAMES.contains(fileName) || hasAnyExtension(fileName, BACKEND_EXTENSIONS);
    }

    private boolean isFrontendFile(String fileName) {
        return FRONTEND_FILE_NAMES.contains(fileName) || hasAnyExtension(fileName, FRONTEND_EXTENSIONS);
    }

    private boolean isDocsFile(String fileName) {
        return hasAnyExtension(fileName, DOCS_EXTENSIONS);
    }

    private boolean isTestFile(Path file) {
        for (Path segment : file) {
            String segmentName = segment.toString().toLowerCase(Locale.ROOT);
            if (segmentName.equals("test") || segmentName.equals("tests") || segmentName.equals("__tests__")) {
                return true;
            }
        }

        String fileName = normalizeFileName(file.getFileName().toString());
        return fileName.contains("test.") || fileName.contains("spec.");
    }

    private boolean isSensitiveFile(String fileName) {
        return configuredBlockedFileNames().contains(fileName)
                || fileName.startsWith(".env.")
                || hasAnyExtension(fileName, SENSITIVE_EXTENSIONS);
    }

    private Set<String> configuredBlockedFileNames() {
        List<String> configuredFileNames = normalizedConfiguredBlockedFileNameSource();
        BlockedFileNameCache cache = blockedFileNameCache;
        if (cache != null && cache.source().equals(configuredFileNames)) {
            return cache.normalizedFileNames();
        }

        Set<String> normalizedFileNames = configuredFileNames.stream()
                .map(this::normalizeFileName)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        blockedFileNameCache = new BlockedFileNameCache(configuredFileNames, normalizedFileNames);
        return normalizedFileNames;
    }

    private List<String> normalizedConfiguredBlockedFileNameSource() {
        List<String> configuredFileNames = repositoryProperties.getBlockedFileNames();
        if (configuredFileNames == null || configuredFileNames.isEmpty()) {
            return List.of();
        }

        return configuredFileNames.stream()
                .filter(java.util.Objects::nonNull)
                .map(String::trim)
                .filter(fileName -> !fileName.isBlank())
                .toList();
    }

    private boolean hasAnyExtension(String fileName, Set<String> extensions) {
        return extensions.stream().anyMatch(fileName::endsWith);
    }

    private String normalizeFileName(String fileName) {
        return Normalizer.normalize(fileName, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    private record BlockedFileNameCache(List<String> source, Set<String> normalizedFileNames) {
    }
}
