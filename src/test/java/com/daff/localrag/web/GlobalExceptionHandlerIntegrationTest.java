package com.daff.localrag.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GlobalExceptionHandlerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void validationErrorsUseCentralizedResponse() throws Exception {
        mockMvc.perform(post("/api/index")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "path": "",
                                  "content": "class Main {}"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Request validation failed"))
                .andExpect(jsonPath("$.path").value("/api/index"))
                .andExpect(jsonPath("$.fields[*].field", hasItem("path")))
                .andExpect(jsonPath("$.fields[*].message", hasItem("path must not be blank")));
    }

    @Test
    void validationFieldsAreReturnedInDeterministicOrder() throws Exception {
        mockMvc.perform(post("/api/retrieve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "",
                                  "limit": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Request validation failed"))
                .andExpect(jsonPath("$.fields[0].field").value("limit"))
                .andExpect(jsonPath("$.fields[0].message").value("limit must be between 1 and 50"))
                .andExpect(jsonPath("$.fields[1].field").value("query"))
                .andExpect(jsonPath("$.fields[1].message").value("query must not be blank"));
    }

    @Test
    void malformedJsonUsesCentralizedResponse() throws Exception {
        mockMvc.perform(post("/api/index")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Malformed JSON request"))
                .andExpect(jsonPath("$.path").value("/api/index"));
    }

    @Test
    void unsupportedContentTypeUsesCentralizedResponse() throws Exception {
        mockMvc.perform(post("/api/index")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("not json"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.error").value("Unsupported Media Type"))
                .andExpect(jsonPath("$.message").value("Unsupported content type"))
                .andExpect(jsonPath("$.path").value("/api/index"))
                .andExpect(jsonPath("$.fields").isArray());
    }

    @Test
    void responseStatusExceptionsUseCentralizedResponse() throws Exception {
        mockMvc.perform(post("/api/scan")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "repoPath": "/path/that/does/not/exist",
                                  "profile": "backend"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Repository path must point to an existing directory"))
                .andExpect(jsonPath("$.path").value("/api/scan"))
                .andExpect(jsonPath("$.message", not(org.hamcrest.Matchers.containsString("java.nio"))));
    }
}
