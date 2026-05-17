package com.daff.localrag.testsupport;

import com.daff.localrag.indexing.ChunkRepository;
import com.daff.localrag.indexing.DocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

public abstract class IntegrationDatabaseTestSupport {

    @Autowired
    protected DocumentRepository documentRepository;

    @Autowired
    protected ChunkRepository chunkRepository;

    @BeforeEach
    void cleanIndexedData() {
        chunkRepository.deleteAll();
        documentRepository.deleteAll();
    }
}
