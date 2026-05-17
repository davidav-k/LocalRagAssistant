package com.daff.localrag.web.response;

public record StorageStatusResponse(
        boolean available,
        String database,
        Long sizeBytes,
        String size
) {
}
