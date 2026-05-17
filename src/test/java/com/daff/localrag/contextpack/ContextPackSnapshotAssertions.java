package com.daff.localrag.contextpack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

final class ContextPackSnapshotAssertions {

    private static final String SNAPSHOT_ROOT = "/snapshots/contextpack/";
    private static final Path SNAPSHOT_SOURCE_ROOT = Path.of("src/test/resources/snapshots/contextpack");
    private static final String UPDATE_SNAPSHOTS_PROPERTY = "localrag.updateSnapshots";

    private ContextPackSnapshotAssertions() {
    }

    static void assertMatchesSnapshot(Class<?> testClass, String snapshotName, String actual) throws IOException {
        String normalizedActual = normalizeLineEndings(actual);
        String expected;
        if (Boolean.getBoolean(UPDATE_SNAPSHOTS_PROPERTY)) {
            Path snapshotPath = SNAPSHOT_SOURCE_ROOT.resolve(snapshotName);
            Files.createDirectories(snapshotPath.getParent());
            Files.writeString(snapshotPath, normalizedActual, StandardCharsets.UTF_8);
            expected = readSnapshotFromSource(snapshotName);
        } else {
            expected = readSnapshot(testClass, snapshotName);
        }
        assertThat(normalizedActual).isEqualTo(expected);
    }

    static String normalizeLineEndings(String value) {
        return value.replace("\r\n", "\n").replace('\r', '\n');
    }

    private static String readSnapshot(Class<?> testClass, String snapshotName) throws IOException {
        try (var input = testClass.getResourceAsStream(SNAPSHOT_ROOT + snapshotName)) {
            assertThat(input)
                    .as("snapshot resource %s%s must exist", SNAPSHOT_ROOT, snapshotName)
                    .isNotNull();
            return normalizeLineEndings(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static String readSnapshotFromSource(String snapshotName) throws IOException {
        Path snapshotPath = SNAPSHOT_SOURCE_ROOT.resolve(snapshotName);
        assertThat(snapshotPath)
                .as("snapshot source %s must exist", snapshotPath)
                .exists();
        return normalizeLineEndings(Files.readString(snapshotPath, StandardCharsets.UTF_8));
    }
}
