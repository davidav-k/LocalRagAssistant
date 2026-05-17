package com.daff.localrag.web.response;

public record ScanResponse(
    String repoPath,
    int filesFound,
    int filesAccepted,
    int filesIgnored
) {
}
