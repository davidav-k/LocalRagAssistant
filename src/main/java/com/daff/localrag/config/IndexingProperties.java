package com.daff.localrag.config;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app.indexing")
public class IndexingProperties {

    @Min(1)
    private int batchSize = 100;

    @Min(1)
    private int flushInterval = 1;

    @Min(1)
    private int maxChunksPerFile = 5_000;

    @Min(1)
    private int progressLogInterval = 100;

    private boolean strictConsistencyCheck;

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public int getFlushInterval() {
        return flushInterval;
    }

    public void setFlushInterval(int flushInterval) {
        this.flushInterval = flushInterval;
    }

    public int getMaxChunksPerFile() {
        return maxChunksPerFile;
    }

    public void setMaxChunksPerFile(int maxChunksPerFile) {
        this.maxChunksPerFile = maxChunksPerFile;
    }

    public int getProgressLogInterval() {
        return progressLogInterval;
    }

    public void setProgressLogInterval(int progressLogInterval) {
        this.progressLogInterval = progressLogInterval;
    }

    public boolean isStrictConsistencyCheck() {
        return strictConsistencyCheck;
    }

    public void setStrictConsistencyCheck(boolean strictConsistencyCheck) {
        this.strictConsistencyCheck = strictConsistencyCheck;
    }
}
