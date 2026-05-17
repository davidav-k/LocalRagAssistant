package com.daff.localrag.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class StorageStatusControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void returnsUnavailableDatabaseSizeForNonPostgreSqlTestDatabase() throws Exception {
        mockMvc.perform(get("/api/status/storage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.database").isString())
                .andExpect(jsonPath("$.size").value("unavailable"));
    }
}
