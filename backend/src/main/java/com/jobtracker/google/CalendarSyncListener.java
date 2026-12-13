package com.jobtracker.google;

import com.jobtracker.interview.InterviewChangedEvent;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Syncs to Google only after the database change has committed, off the request thread: the user
 * never waits on Google, and a Google outage never rolls back their edit.
 */
@Component
public class CalendarSyncListener {

    private final GoogleCalendarService google;

    public CalendarSyncListener(GoogleCalendarService google) {
        this.google = google;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onInterviewChanged(InterviewChangedEvent event) {
        if (event.deletedGoogleEventId() != null) {
            google.deleteEvent(event.ownerId(), event.deletedGoogleEventId());
        } else {
            google.sync(event.ownerId(), event.interviewId());
        }
    }
}
