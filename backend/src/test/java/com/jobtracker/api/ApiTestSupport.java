package com.jobtracker.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobtracker.PostgresTestBase;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@AutoConfigureMockMvc
abstract class ApiTestSupport extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    String register() throws Exception {
        return register("user-" + UUID.randomUUID() + "@example.com");
    }

    String register(String email) throws Exception {
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"password123\",\"displayName\":\"Test\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(body).get("token").asText();
    }

    /** For fixed addresses (e.g. the admin) that may exist from an earlier run against the same database. */
    String registerOrLogin(String email) throws Exception {
        var result = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"password123\",\"displayName\":\"Test\"}"))
                .andReturn().getResponse();
        if (result.getStatus() == 409) {
            result = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + email + "\",\"password\":\"password123\"}")).andReturn().getResponse();
        }
        return "Bearer " + json.readTree(result.getContentAsString()).get("token").asText();
    }

    long createApplication(String auth, String company) throws Exception {
        return read(mvc.perform(post("/api/applications").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"company\":\"" + company + "\",\"roleTitle\":\"Backend Engineer\",\"source\":\"LINKEDIN\"}"))
                .andExpect(status().isCreated())).get("id").asLong();
    }

    ResultActions move(String auth, long id, String status) throws Exception {
        return mvc.perform(post("/api/applications/" + id + "/status").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + status + "\"}"));
    }

    JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
