package com.jobtracker.interview;

/** Published after an interview is created, changed or deleted, for calendar sync after commit. */
public record InterviewChangedEvent(Long ownerId, Long interviewId, String deletedGoogleEventId) {
}
