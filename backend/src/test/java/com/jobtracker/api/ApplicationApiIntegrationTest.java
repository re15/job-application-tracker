package com.jobtracker.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class ApplicationApiIntegrationTest extends ApiTestSupport {

    @Test
    void statusChangesAreRecordedAndDriveReminders() throws Exception {
        String auth = register();
        long id = createApplication(auth, "Acme");

        move(auth, id, "APPLIED").andExpect(status().isOk()).andExpect(jsonPath("$.appliedOn").isNotEmpty());
        JsonNode detail = read(mvc.perform(get("/api/applications/" + id).header("Authorization", auth)));
        assertThat(detail.at("/reminders/0/message").asText()).isEqualTo("Follow up with Acme if you haven't heard back");
        assertThat(detail.at("/reminders/0/automatic").asBoolean()).isTrue();

        mvc.perform(post("/api/applications/" + id + "/status").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"REJECTED\",\"note\":\"Position filled\"}")).andExpect(status().isOk());
        detail = read(mvc.perform(get("/api/applications/" + id).header("Authorization", auth)));
        List<String> history = new ArrayList<>();
        detail.get("history").forEach(h -> history.add(h.get("to").asText()));
        assertThat(history).containsExactly("SAVED", "APPLIED", "REJECTED");
        assertThat(detail.at("/history/2/note").asText()).isEqualTo("Position filled");
        assertThat(detail.at("/reminders/0/done").asBoolean()).as("follow-up closed by the answer").isTrue();
    }

    @Test
    void schedulingAnInterviewMovesTheCardAndAddsAThankYouReminder() throws Exception {
        String auth = register();
        long id = createApplication(auth, "Globex");
        move(auth, id, "APPLIED");

        mvc.perform(post("/api/applications/" + id + "/interviews").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startsAt\":\"2030-05-01T09:00:00Z\",\"durationMinutes\":45,\"kind\":\"TECHNICAL\","
                                + "\"interviewer\":\"Dana\"}"))
                .andExpect(status().isCreated());

        JsonNode detail = read(mvc.perform(get("/api/applications/" + id).header("Authorization", auth)));
        assertThat(detail.at("/application/status").asText()).isEqualTo("INTERVIEW");
        assertThat(detail.at("/application/nextInterviewAt").asText()).isEqualTo("2030-05-01T09:00:00Z");
        assertThat(detail.get("reminders").findValuesAsText("message"))
                .contains("Send a thank-you note to Dana after the technical interview");

        long interviewId = detail.at("/interviews/0/id").asLong();
        String ics = mvc.perform(get("/api/interviews/" + interviewId + "/ics").header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("text/calendar"))
                .andReturn().getResponse().getContentAsString();
        assertThat(ics).contains("SUMMARY:Interview: Globex (technical)", "DTSTART:20300501T090000Z",
                "DTEND:20300501T094500Z");
    }

    @Test
    void boardOrderFollowsDragAndDrop() throws Exception {
        String auth = register();
        long a = createApplication(auth, "A");
        long b = createApplication(auth, "B");
        long c = createApplication(auth, "C");
        // New cards go on top: C, B, A. Move A before C.
        mvc.perform(post("/api/applications/" + a + "/status").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"SAVED\",\"beforeId\":" + c + "}")).andExpect(status().isOk());
        JsonNode saved = read(mvc.perform(get("/api/applications/board").header("Authorization", auth)))
                .at("/columns/SAVED");
        assertThat(saved.findValuesAsText("company")).containsExactly("A", "C", "B");
        // Moving within a column records no history.
        JsonNode detail = read(mvc.perform(get("/api/applications/" + a).header("Authorization", auth)));
        assertThat(detail.get("history")).hasSize(1);
        assertThat(b).isPositive();
    }

    @Test
    void searchAndFilter() throws Exception {
        String auth = register();
        createApplication(auth, "Initech");
        long other = createApplication(auth, "Umbrella 100% Corp");
        move(auth, other, "APPLIED");

        mvc.perform(get("/api/applications").param("q", "inite").header("Authorization", auth))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].company").value("Initech"));
        mvc.perform(get("/api/applications").param("q", "100%").header("Authorization", auth))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/applications").param("status", "APPLIED").header("Authorization", auth))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].company").value("Umbrella 100% Corp"));
    }

    @Test
    void validationErrorsAreReportedPerField() throws Exception {
        String auth = register();
        mvc.perform(post("/api/applications").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"company\":\"\",\"roleTitle\":\"x\",\"salaryMin\":90,\"salaryMax\":50,"
                                + "\"jobUrl\":\"javascript:alert(1)\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.company").exists())
                .andExpect(jsonPath("$.errors.jobUrl").exists())
                .andExpect(jsonPath("$.errors.salaryRangeValid").exists());
    }

    @Test
    void usersCannotSeeOrChangeEachOthersApplications() throws Exception {
        String alice = register();
        String bob = register();
        long id = createApplication(alice, "Secret Co");

        mvc.perform(get("/api/applications/" + id).header("Authorization", bob)).andExpect(status().isNotFound());
        move(bob, id, "APPLIED").andExpect(status().isNotFound());
        mvc.perform(delete("/api/applications/" + id).header("Authorization", bob)).andExpect(status().isNotFound());
        mvc.perform(get("/api/applications").header("Authorization", bob)).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/applications").header("Authorization", alice)).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void statisticsCountTheWholeJourney() throws Exception {
        String auth = register();
        long a = createApplication(auth, "One");
        long b = createApplication(auth, "Two");
        createApplication(auth, "Three"); // saved only: not counted as applied
        move(auth, a, "APPLIED");
        move(auth, a, "INTERVIEW");
        move(auth, a, "REJECTED"); // still counts as interviewed
        move(auth, b, "APPLIED");

        JsonNode overview = read(mvc.perform(get("/api/stats").header("Authorization", auth))).get("overview");
        assertThat(overview.get("total").asInt()).isEqualTo(3);
        assertThat(overview.get("applied").asInt()).isEqualTo(2);
        assertThat(overview.get("interviewed").asInt()).isEqualTo(1);
        assertThat(overview.get("interviewRate").asDouble()).isEqualTo(0.5);
        assertThat(overview.get("awaitingReply").asInt()).isEqualTo(1);
    }

    @Test
    void adminEndpointNeedsTheAdminRole() throws Exception {
        mvc.perform(get("/api/admin/overview").header("Authorization", register())).andExpect(status().isForbidden());
        String admin = registerOrLogin("admin@example.com");
        mvc.perform(get("/api/admin/overview").header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.users").isNumber());
        mvc.perform(get("/api/admin/overview")).andExpect(status().isUnauthorized());
    }

    @Test
    void calendarFeedIsPrivateAndRotatable() throws Exception {
        String auth = register();
        long id = createApplication(auth, "Feedly Inc");
        mvc.perform(post("/api/applications/" + id + "/interviews").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startsAt\":\"2030-01-01T10:00:00Z\",\"kind\":\"PHONE_SCREEN\"}"));
        String url = read(mvc.perform(get("/api/calendar/feed").header("Authorization", auth))).get("url").asText();
        String path = url.substring(url.indexOf("/api/"));

        assertThat(mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .contains("Interview: Feedly Inc (phone screen)");

        mvc.perform(post("/api/calendar/feed/rotate").header("Authorization", auth)).andExpect(status().isOk());
        mvc.perform(get(path)).andExpect(status().isNotFound());
    }
}
