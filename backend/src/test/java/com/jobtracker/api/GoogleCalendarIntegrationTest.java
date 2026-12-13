package com.jobtracker.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.util.UriComponentsBuilder;

/** The full OAuth 2.0 + PKCE flow and event sync, against a local fake of Google's endpoints. */
class GoogleCalendarIntegrationTest extends ApiTestSupport {

    private static final FakeGoogle GOOGLE = FakeGoogle.INSTANCE;

    @DynamicPropertySource
    static void google(DynamicPropertyRegistry registry) {
        registry.add("app.google.client-id", () -> "test-client");
        registry.add("app.google.client-secret", () -> "test-secret");
        registry.add("app.google.token-url", () -> GOOGLE.url() + "/token");
        registry.add("app.google.userinfo-url", () -> GOOGLE.url() + "/userinfo");
        registry.add("app.google.revoke-url", () -> GOOGLE.url() + "/revoke");
        registry.add("app.google.api-url", () -> GOOGLE.url());
        registry.add("app.public-url", () -> "http://app.test");
    }

    @Autowired
    NamedParameterJdbcTemplate jdbc;

    @Test
    void connectSyncAndDisconnect() throws Exception {
        String auth = register();
        mvc.perform(get("/api/integrations/google").header("Authorization", auth))
                .andExpect(jsonPath("$.available").value(true)).andExpect(jsonPath("$.connected").value(false));

        // 1. Start: the consent URL carries a PKCE S256 challenge and a one-time state.
        String consent = read(mvc.perform(post("/api/integrations/google/connect").header("Authorization", auth)))
                .get("url").asText();
        Map<String, String> q = UriComponentsBuilder.fromUriString(consent).build().getQueryParams().toSingleValueMap();
        assertThat(q).containsEntry("code_challenge_method", "S256").containsEntry("access_type", "offline")
                .containsKey("code_challenge");
        assertThat(q.get("scope")).contains("calendar.events");
        String state = q.get("state");

        // 2. Google redirects back (no JWT on this request) and we exchange the code with the verifier.
        mvc.perform(get("/api/integrations/google/callback").param("code", "good-code").param("state", state))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "http://app.test/settings?google=connected"));
        assertThat(GOOGLE.callsTo("POST", "/token").get(0).body()).contains("code_verifier=", "grant_type=authorization_code");

        // Tokens are stored encrypted, never in plain text.
        String stored = jdbc.queryForObject("SELECT refresh_token_enc FROM google_connections c JOIN users u "
                + "ON u.id = c.user_id ORDER BY c.connected_at DESC LIMIT 1", Map.of(), String.class);
        assertThat(stored).isNotBlank().doesNotContain("refresh-456");

        // The state is single-use: replaying the callback fails.
        mvc.perform(get("/api/integrations/google/callback").param("code", "good-code").param("state", state))
                .andExpect(header().string("Location", "http://app.test/settings?google=failed"));

        mvc.perform(get("/api/integrations/google").header("Authorization", auth))
                .andExpect(jsonPath("$.connected").value(true))
                .andExpect(jsonPath("$.googleEmail").value("someone@gmail.example"));

        // 3. A new interview is pushed to Google after commit, asynchronously.
        long app = createApplication(auth, "Calendar Corp");
        int before = GOOGLE.callsTo("POST", "/events").size();
        long interview = read(mvc.perform(post("/api/applications/" + app + "/interviews").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startsAt\":\"2030-02-03T10:00:00Z\",\"kind\":\"TECHNICAL\"}"))).get("id").asLong();
        await(() -> GOOGLE.callsTo("POST", "/events").size() > before);
        assertThat(GOOGLE.callsTo("POST", "/events").get(before).body())
                .contains("Interview: Calendar Corp (technical)", "2030-02-03T10:00:00Z");
        await(() -> eventId(interview) != null);

        // Editing updates the same event; deleting removes it.
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/interviews/" + interview)
                .header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content("{\"startsAt\":\"2030-02-03T11:00:00Z\",\"kind\":\"TECHNICAL\"}")).andExpect(status().isOk());
        String eventId = eventId(interview);
        await(() -> GOOGLE.callsTo("PUT", "/events/" + eventId).size() == 1);
        mvc.perform(delete("/api/interviews/" + interview).header("Authorization", auth))
                .andExpect(status().isNoContent());
        await(() -> GOOGLE.callsTo("DELETE", "/events/" + eventId).size() == 1);

        // 4. Disconnect revokes the token and removes the connection.
        mvc.perform(delete("/api/integrations/google").header("Authorization", auth)).andExpect(status().isNoContent());
        var revokes = GOOGLE.callsTo("POST", "/revoke");
        assertThat(revokes.get(revokes.size() - 1).body()).contains("refresh-456");
        mvc.perform(get("/api/integrations/google").header("Authorization", auth))
                .andExpect(jsonPath("$.connected").value(false));
    }

    @Test
    void deniedOrBrokenCallbacksSendTheUserBackWithAReason() throws Exception {
        mvc.perform(get("/api/integrations/google/callback").param("error", "access_denied"))
                .andExpect(header().string("Location", "http://app.test/settings?google=denied"));
        mvc.perform(get("/api/integrations/google/callback").param("code", "x").param("state", "forged"))
                .andExpect(header().string("Location", "http://app.test/settings?google=failed"));
    }

    private String eventId(long interviewId) {
        return jdbc.queryForObject("SELECT google_event_id FROM interviews WHERE id = :id", Map.of("id", interviewId),
                String.class);
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(5));
        while (!condition.getAsBoolean()) {
            if (Instant.now().isAfter(deadline)) {
                throw new AssertionError("Condition not met within 5 seconds");
            }
            Thread.sleep(50);
        }
    }
}
