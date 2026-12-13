package com.jobtracker.application;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * What should happen automatically when an application moves between columns. A pure function, so the
 * rules are unit-testable and listed in one place:
 *
 * <ul>
 *   <li>→ APPLIED: record the date, and schedule "follow up if you haven't heard back" after the
 *       user's follow-up interval (0 = off)</li>
 *   <li>→ INTERVIEW / REJECTED: they replied, so pending automatic follow-ups are closed</li>
 *   <li>→ OFFER: close follow-ups and add "reply to the offer" in 2 days</li>
 * </ul>
 * Reminders the user created by hand are never touched.
 */
public final class Workflow {

    public sealed interface Action permits SetAppliedDate, CreateReminder, CloseAutomaticReminders {
    }

    public record SetAppliedDate() implements Action {
    }

    public record CreateReminder(Duration dueIn, String message) implements Action {
    }

    public record CloseAutomaticReminders() implements Action {
    }

    private Workflow() {
    }

    public static List<Action> onStatusChange(ApplicationStatus from, ApplicationStatus to, String company,
            boolean hasAppliedDate, int followUpDays) {
        List<Action> actions = new ArrayList<>();
        if (from == to) {
            return actions;
        }
        switch (to) {
            case APPLIED -> {
                if (!hasAppliedDate) {
                    actions.add(new SetAppliedDate());
                }
                if (followUpDays > 0 && (from == null || from == ApplicationStatus.SAVED)) {
                    actions.add(new CreateReminder(Duration.ofDays(followUpDays),
                            "Follow up with " + company + " if you haven't heard back"));
                }
            }
            case INTERVIEW, REJECTED -> {
                if (!hasAppliedDate) {
                    actions.add(new SetAppliedDate());
                }
                actions.add(new CloseAutomaticReminders());
            }
            case OFFER -> {
                if (!hasAppliedDate) {
                    actions.add(new SetAppliedDate());
                }
                actions.add(new CloseAutomaticReminders());
                actions.add(new CreateReminder(Duration.ofDays(2), "Reply to the offer from " + company));
            }
            case SAVED -> { }
        }
        return actions;
    }
}
