package com.daff.localrag.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.repository")
public class RepositoryProperties {

    private String allowedRoot;
    private long maxFileSizeBytes;
    private SecurityConfig security = new SecurityConfig();
    private ScannerConfig scanner = new ScannerConfig();

    @Getter
    @Setter
    public static class SecurityConfig {
        private List<String> blockedPaths = new ArrayList<>();
        private List<String> blockedFileNames = new ArrayList<>();
        private Set<String> sensitiveExtensions = new HashSet<>();
    }

    @Getter
    @Setter
    public static class ScannerConfig {
        private Set<String> ignoredDirectories = new HashSet<>();
        private Set<String> ignoredExtensions = new HashSet<>();
        private ProfileConfig backend = new ProfileConfig();
        private ProfileConfig frontend = new ProfileConfig();
        private ProfileConfig docs = new ProfileConfig();
    }

    @Getter
    @Setter
    public static class ProfileConfig {
        private Set<String> extensions = new HashSet<>();
        private Set<String> fileNames = new HashSet<>();
    }
}
