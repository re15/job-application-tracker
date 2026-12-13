package com.jobtracker.application;

/** Board columns, in pipeline order. */
public enum ApplicationStatus {
    SAVED,
    APPLIED,
    INTERVIEW,
    OFFER,
    REJECTED;

    public boolean isClosed() {
        return this == OFFER || this == REJECTED;
    }
}
