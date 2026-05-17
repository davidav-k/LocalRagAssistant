package com.daff.localrag.web.controller;

import java.nio.file.Files;
import java.nio.file.Path;

import com.daff.localrag.config.RepositoryProperties;
import com.daff.localrag.scanner.RepositoryScanner;
import com.daff.localrag.web.RepositoryPathResolver;
import com.daff.localrag.web.request.ScanRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class ScanControllerTest {

    @TempDir
    Path tempDir;

    @Test
    void scanRejectsMissingAllowedRootWithClearMessage() {
        ScanController controller = scanControllerWithAllowedRoot("");

        assertThatThrownBy(() -> controller.scan(new ScanRequest("/repo", "backend")))
            .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(exception.getReason()).isEqualTo("Allowed repository root is not configured");
            });
    }

    @Test
    void scanRejectsInvalidAllowedRootWithClearMessage() {
        Path missingRoot = tempDir.resolve("missing-root");
        ScanController controller = scanControllerWithAllowedRoot(missingRoot.toString());

        assertThatThrownBy(() -> controller.scan(new ScanRequest("/repo", "backend")))
            .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
                assertThat(exception.getReason()).isEqualTo("Allowed repository root is invalid");
            });
    }

    @Test
    void scanRejectsAllowedRootFileWithClearMessage() throws Exception {
        Path allowedRootFile = Files.writeString(tempDir.resolve("allowed-root.txt"), "not a directory\n");
        ScanController controller = scanControllerWithAllowedRoot(allowedRootFile.toString());

        assertThatThrownBy(() -> controller.scan(new ScanRequest("/repo", "backend")))
            .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
                assertThat(exception.getReason()).isEqualTo("Allowed repository root must point to an existing directory");
            });
    }

    private static ScanController scanControllerWithAllowedRoot(String allowedRoot) {
        RepositoryProperties properties = new RepositoryProperties();
        properties.setAllowedRoot(allowedRoot);
        return new ScanController(mock(RepositoryScanner.class), new RepositoryPathResolver(properties));
    }
}
