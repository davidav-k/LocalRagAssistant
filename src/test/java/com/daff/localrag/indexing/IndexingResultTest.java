package com.daff.localrag.indexing;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IndexingResultTest {

    @Test
    void convenienceConstructorDoesNotInferSkippedAsUnchanged() {
        IndexingResult result = new IndexingResult("src/Large.java", false, 0, true);

        assertThat(result.skipped()).isTrue();
        assertThat(result.unchanged()).isFalse();
    }

    @Test
    void detailedConvenienceConstructorDoesNotInferSkippedAsUnchanged() {
        IndexingResult result = new IndexingResult(
                "src/Large.java",
                false,
                0,
                0,
                0,
                true,
                false,
                false
        );

        assertThat(result.skipped()).isTrue();
        assertThat(result.unchanged()).isFalse();
    }
}
