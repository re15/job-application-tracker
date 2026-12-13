package com.jobtracker.interview;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class InterviewDtos {

    private InterviewDtos() {
    }

    public record InterviewRequest(
            @NotNull Instant startsAt,
            @Min(5) @Max(600) Integer durationMinutes,
            @NotNull InterviewKind kind,
            @Size(max = 500) String location,
            @Size(max = 200) String interviewer,
            @Size(max = 10000) String notes,
            Outcome outcome) {
    }

    public record InterviewResponse(Long id, Long applicationId, String company, String roleTitle, Instant startsAt,
            int durationMinutes, InterviewKind kind, String location, String interviewer, String notes,
            Outcome outcome, boolean onGoogleCalendar, String calendarSyncError) {
    }
}
