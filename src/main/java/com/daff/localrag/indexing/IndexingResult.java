package com.daff.localrag.indexing;

public record IndexingResult(
        String path,
        boolean indexed,
        int chunksStored,
        int embeddingsStored,
        int batchCount,
        boolean skipped,
        boolean created,
        boolean updated,
        boolean unchanged
) {
    public IndexingResult(String path, boolean indexed, int chunksStored, boolean skipped) {
        this(path, indexed, chunksStored, 0, 0, skipped, indexed, false, false);
    }

    public IndexingResult(
            String path,
            boolean indexed,
            int chunksStored,
            int embeddingsStored,
            boolean skipped,
            boolean created,
            boolean updated
    ) {
        this(path, indexed, chunksStored, embeddingsStored, 0, skipped, created, updated, false);
    }

    public IndexingResult(
            String path,
            boolean indexed,
            int chunksStored,
            int embeddingsStored,
            int batchCount,
            boolean skipped,
            boolean created,
            boolean updated
    ) {
        this(path, indexed, chunksStored, embeddingsStored, batchCount, skipped, created, updated, false);
    }
}
