package com.daff.localrag.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class WebUiPageIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void pageRendersRepositoryIndexingRetrievalAndContextPackControls() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Local RAG Assistant")))
                .andExpect(content().string(containsString("data-theme=\"dark\"")))
                .andExpect(content().string(containsString("id=\"repoPath\"")))
                .andExpect(content().string(containsString("id=\"repoPath-error\"")))
                .andExpect(content().string(containsString("id=\"profile\"")))
                .andExpect(content().string(containsString("value=\"all\"")))
                .andExpect(content().string(containsString("value=\"backend\"")))
                .andExpect(content().string(containsString("value=\"frontend\"")))
                .andExpect(content().string(containsString("value=\"docs\"")))
                .andExpect(content().string(containsString("value=\"tests\"")))
                .andExpect(content().string(containsString("id=\"scan-button\"")))
                .andExpect(content().string(containsString("id=\"index-button\"")))
                .andExpect(content().string(containsString("id=\"retrievalMode\"")))
                .andExpect(content().string(containsString("value=\"keyword\"")))
                .andExpect(content().string(containsString("value=\"semantic\"")))
                .andExpect(content().string(containsString("value=\"hybrid\"")))
                .andExpect(content().string(containsString("id=\"context-pack-markdown\"")))
                .andExpect(content().string(containsString("id=\"copy-context-pack-button\"")))
                .andExpect(content().string(containsString("id=\"download-context-pack-button\"")))
                .andExpect(content().string(containsString("Context Pack Preview")))
                .andExpect(content().string(containsString("href=\"/style.css\"")))
                .andExpect(content().string(containsString("src=\"/app.js\"")));
    }

    @Test
    void pageRendersStatusAndErrorContainersForProgressiveUiStates() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"indexing-status\"")))
                .andExpect(content().string(containsString("id=\"retrieval-status\"")))
                .andExpect(content().string(containsString("id=\"context-pack-status\"")))
                .andExpect(content().string(containsString("id=\"scan-error\"")))
                .andExpect(content().string(containsString("id=\"index-error\"")))
                .andExpect(content().string(containsString("id=\"retrieval-error\"")))
                .andExpect(content().string(containsString("id=\"context-pack-error\"")))
                .andExpect(content().string(containsString("Scan Status")))
                .andExpect(content().string(containsString("Indexing Status")))
                .andExpect(content().string(containsString("code-window")));
    }

    @Test
    void stylesheetIsServedAsStaticResource() throws Exception {
        mockMvc.perform(get("/style.css"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(".code-window")))
                .andExpect(content().string(containsString(".markdown-window")))
                .andExpect(content().string(containsString(".status-line.busy")))
                .andExpect(content().string(containsString(".field-error")))
                .andExpect(content().string(containsString("background: #111827")))
                .andExpect(content().string(containsString("background: #1f2937")));
    }

    @Test
    void scriptIsServedAsStaticResource() throws Exception {
        mockMvc.perform(get("/app.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/api/status/storage")))
                .andExpect(content().string(containsString("Repository path is required for scanning and indexing.")))
                .andExpect(content().string(containsString("Limit must be between 1 and 50.")))
                .andExpect(content().string(containsString("Context pack is empty for this query and scope.")));
    }
}
