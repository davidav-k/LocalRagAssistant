package com.daff.localrag.scanner;

import com.daff.localrag.config.RepositoryProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

@Component
@RequiredArgsConstructor
@Slf4j
public class RepositoryFileFilter {

    private final RepositoryProperties props;

    public boolean shouldSkipDirectory(Path directory) {
        Path fileName = directory.getFileName();
        if (fileName == null) return false;

        return props.getScanner().getIgnoredDirectories()
                .contains(normalizeFileName(fileName.toString()));
    }

    public boolean isAcceptedFile(Path file, ScanProfile profile, long fileSizeBytes) {
        Path pathFileName = file.getFileName();
        if (pathFileName == null) return false;

        String fileName = normalizeFileName(pathFileName.toString());

        if (fileSizeBytes > props.getMaxFileSizeBytes()) {
            log.debug("[Indexing] Skipping oversized file path={} sizeBytes={}", file, fileSizeBytes);
            return false;
        }

        if (isSensitiveOrBlocked(fileName)) return false;

        if (props.getScanner().getIgnoredExtensions().stream().anyMatch(fileName::endsWith)) return false;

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
        var backend = props.getScanner().getBackend();
        return backend.getFileNames().contains(fileName) || hasAnyExtension(fileName, backend.getExtensions());
    }

    private boolean isFrontendFile(String fileName) {
        var frontend = props.getScanner().getFrontend();
        return frontend.getFileNames().contains(fileName) || hasAnyExtension(fileName, frontend.getExtensions());
    }

    private boolean isDocsFile(String fileName) {
        return hasAnyExtension(fileName, props.getScanner().getDocs().getExtensions());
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

    private boolean isSensitiveOrBlocked(String fileName) {
        var security = props.getSecurity();
        boolean blockedFileName = security.getBlockedFileNames() != null
                && security.getBlockedFileNames().stream()
                .filter(Objects::nonNull)
                .map(this::normalizeFileName)
                .anyMatch(fileName::equals);
        boolean sensitiveExtension = security.getSensitiveExtensions() != null
                && hasAnyExtension(fileName, security.getSensitiveExtensions());
        return blockedFileName
                || fileName.startsWith(".env.")
                || sensitiveExtension;
    }

    private boolean hasAnyExtension(String fileName, Set<String> extensions) {
        return extensions.stream().anyMatch(fileName::endsWith);
    }

    private String normalizeFileName(String fileName) {
        return Normalizer.normalize(fileName, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }
}
