package com.daff.localrag.web.response;

public record IndexResponse(
        String path,
        boolean indexed,
        int chunksStored,
        boolean skipped,
        boolean unchanged
) {
}
