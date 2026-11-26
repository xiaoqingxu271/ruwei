package com.lc.aiphotoediting.tool;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ToolControllerTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void listsRegisteredToolsWithMetadata() throws Exception {
        Cookie session = register();

        mvc.perform(get("/api/tools").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(17)))
                .andExpect(jsonPath("$[*].name", hasItem("flip_layer")))
                .andExpect(jsonPath("$[?(@.name == 'adjust_image')].queued").value(true))
                .andExpect(jsonPath("$[?(@.name == 'adjust_image')].schema.properties.brightness")
                        .exists())
                .andExpect(jsonPath("$[?(@.name == 'replace_background')].needs_approval").value(true))
                .andExpect(jsonPath("$[?(@.name == 'replace_background')].schema.properties.prompt")
                        .exists())
                .andExpect(jsonPath("$[?(@.name == 'replace_background')].schema.properties"
                        + ".negative_prompt").exists())
                .andExpect(jsonPath("$[?(@.name == 'flip_layer')].queued").value(false))
                .andExpect(jsonPath("$[?(@.name == 'flip_layer')].session_required").value(true))
                .andExpect(jsonPath("$[?(@.name == 'flip_layer')].needs_approval").value(false))
                .andExpect(jsonPath("$[?(@.name == 'flip_layer')].label").value("翻转"))
                .andExpect(jsonPath("$[?(@.name == 'flip_layer')].schema.properties.direction")
                        .exists());
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(get("/api/tools"))
                .andExpect(status().isUnauthorized());
    }

    private Cookie register() throws Exception {
        String username = "tools_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return result.getResponse().getCookie("session");
    }
}
