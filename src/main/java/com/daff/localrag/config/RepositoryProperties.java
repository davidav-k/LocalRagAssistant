package com.daff.localrag.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;

@Validated
@Setter
@Getter
@ConfigurationProperties(prefix = "app.repository")
public class RepositoryProperties {

    private String allowedRoot;

    private long maxFileSizeBytes = 1_048_576;

    private List<String> blockedPaths = new ArrayList<>(List.of(
            "/",
            "/bin",
            "/etc",
            "/proc",
            "/run",
            "/sbin",
            "/sys",
            "/System",
            "/dev",
            "/var/run",
            "/var/lib/docker",
            "~/.ssh",
            "~/.gnupg",
            "~/.aws",
            "~/.azure",
            "~/.docker",
            "~/.config",
            "~/.local"
    ));

    private List<String> blockedFileNames = new ArrayList<>(List.of(
            ".env",
            ".netrc",
            ".npmrc",
            ".pypirc",
            "credentials",
            "credentials.json",
            "secrets",
            "secrets.json",
            "secrets.yml",
            "secrets.yaml",
            "id_dsa",
            "id_ecdsa",
            "id_ed25519",
            "id_rsa",
            "known_hosts"
    ));

}
