package com.daff.localrag.integration;

import com.daff.localrag.indexing.IndexingService;
import com.daff.localrag.retrieval.RetrievalMode;
import com.daff.localrag.retrieval.RetrievalService;
import com.daff.localrag.testsupport.PostgreSqlContainerIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "app.embedding.enabled=false"
})
@AutoConfigureMockMvc
class PostgreSqlContainerSchemaIntegrationTest extends PostgreSqlContainerIntegrationTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private IndexingService indexingService;

    @Autowired
    private RetrievalService retrievalService;

    @Test
    void flywayCreatesPgvectorSchemaAndKeywordLifecycleWorksAgainstPostgreSql() {
        Boolean vectorAvailable = jdbcTemplate.queryForObject(
                "select exists (select 1 from pg_extension where extname = 'vector')",
                Boolean.class
        );
        String embeddingType = jdbcTemplate.queryForObject(
                """
                        select udt_name
                        from information_schema.columns
                        where table_name = 'chunks'
                          and column_name = 'embedding'
                        """,
                String.class
        );

        indexingService.index("/repos/postgres", "backend", "src/Main.java", "class Main { void pgNeedle() {} }\n");

        assertThat(vectorAvailable).isTrue();
        assertThat(embeddingType).isEqualTo("vector");
        assertThat(documentRepository.countByRepositoryRootAndProfile("/repos/postgres", "backend")).isEqualTo(1);
        assertThat(chunkRepository.countByRepositoryRootAndProfile("/repos/postgres", "backend")).isEqualTo(1);
        assertThat(retrievalService.retrieve("pgNeedle", 5, RetrievalMode.KEYWORD, "/repos/postgres", "backend")
                .resultsCount()).isEqualTo(1);
    }

    @Test
    void storageStatusReportsPostgreSqlDatabaseSize() throws Exception {
        mockMvc.perform(get("/api/status/storage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.database").value("PostgreSQL"))
                .andExpect(jsonPath("$.sizeBytes").isNumber())
                .andExpect(jsonPath("$.size").isString());
    }
}
