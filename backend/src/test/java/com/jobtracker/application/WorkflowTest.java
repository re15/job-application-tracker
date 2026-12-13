package com.jobtracker.application;

import static com.jobtracker.application.ApplicationStatus.APPLIED;
import static com.jobtracker.application.ApplicationStatus.INTERVIEW;
import static com.jobtracker.application.ApplicationStatus.OFFER;
import static com.jobtracker.application.ApplicationStatus.REJECTED;
import static com.jobtracker.application.ApplicationStatus.SAVED;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class WorkflowTest {

    @Test
    void applyingSetsTheDateAndSchedulesAFollowUp() {
        List<Workflow.Action> actions = Workflow.onStatusChange(SAVED, APPLIED, "Acme", false, 7);
        assertThat(actions).containsExactly(new Workflow.SetAppliedDate(),
                new Workflow.CreateReminder(Duration.ofDays(7), "Follow up with Acme if you haven't heard back"));
    }

    @Test
    void noFollowUpWhenTheUserTurnedThemOff() {
        assertThat(Workflow.onStatusChange(SAVED, APPLIED, "Acme", true, 0)).isEmpty();
    }

    @Test
    void movingBackToAppliedFromLaterStagesDoesNotScheduleAnotherFollowUp() {
        assertThat(Workflow.onStatusChange(INTERVIEW, APPLIED, "Acme", true, 7)).isEmpty();
    }

    @Test
    void anAnswerClosesAutomaticFollowUps() {
        assertThat(Workflow.onStatusChange(APPLIED, INTERVIEW, "Acme", true, 7))
                .containsExactly(new Workflow.CloseAutomaticReminders());
        assertThat(Workflow.onStatusChange(APPLIED, REJECTED, "Acme", true, 7))
                .containsExactly(new Workflow.CloseAutomaticReminders());
    }

    @Test
    void anOfferAddsAReplyReminder() {
        assertThat(Workflow.onStatusChange(INTERVIEW, OFFER, "Acme", true, 7)).containsExactly(
                new Workflow.CloseAutomaticReminders(),
                new Workflow.CreateReminder(Duration.ofDays(2), "Reply to the offer from Acme"));
    }

    @Test
    void skippingStraightToInterviewStillRecordsAnAppliedDate() {
        assertThat(Workflow.onStatusChange(SAVED, INTERVIEW, "Acme", false, 7))
                .startsWith(new Workflow.SetAppliedDate());
    }

    @Test
    void sameStatusDoesNothing() {
        assertThat(Workflow.onStatusChange(APPLIED, APPLIED, "Acme", true, 7)).isEmpty();
    }
}
