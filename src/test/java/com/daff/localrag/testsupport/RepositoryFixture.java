package com.daff.localrag.testsupport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class RepositoryFixture {

    private RepositoryFixture() {
    }

    public static Path createRepository(Path root, String name) throws IOException {
        return Files.createDirectories(root.resolve(name));
    }

    public static Path writeFile(Path repository, String relativePath, String content) throws IOException {
        Path file = repository.resolve(relativePath);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }

    public static String canonicalRoot(Path repository) throws IOException {
        return repository.toRealPath().toString();
    }
}
