package com.jobtracker.application;

import com.jobtracker.interview.InterviewDtos.InterviewResponse;
import com.jobtracker.reminder.ReminderDtos.ReminderResponse;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class ApplicationDtos {

    private ApplicationDtos() {
    }

    public record ApplicationRequest(
            @NotBlank @Size(max = 120) String company,
            @NotBlank @Size(max = 160) String roleTitle,
            @Size(max = 120) String location,
            WorkMode workMode,
            @PositiveOrZero BigDecimal salaryMin,
            @PositiveOrZero BigDecimal salaryMax,
            @Pattern(regexp = "[A-Za-z]{3}", message = "must be a 3-letter currency code") String salaryCurrency,
            @Size(max = 2048) @Pattern(regexp = "^$|^https?://.+", message = "must start with http:// or https://")
            String jobUrl,
            Source source,
            /* Only used when creating; later changes go through /status so they are recorded. */
            ApplicationStatus status,
            @Min(1) @Max(3) Integer priority,
            LocalDate appliedOn,
            @Size(max = 120) String contactName,
            @Email @Size(max = 255) String contactEmail,
            @Size(max = 10000) String notes) {

        @AssertTrue(message = "minimum salary must not be higher than the maximum")
        boolean isSalaryRangeValid() {
            return salaryMin == null || salaryMax == null || salaryMin.compareTo(salaryMax) <= 0;
        }
    }

    public record StatusRequest(@NotNull ApplicationStatus status, @Size(max = 500) String note,
            /* Board position: place the card before this application (null = end of column). */
            Long beforeId) {
    }

    public record ApplicationResponse(Long id, String company, String roleTitle, String location, WorkMode workMode,
            BigDecimal salaryMin, BigDecimal salaryMax, String salaryCurrency, String jobUrl, Source source,
            ApplicationStatus status, int priority, LocalDate appliedOn, String contactName, String contactEmail,
            String notes, double boardPosition, Instant statusChangedAt, long daysInStatus, boolean stale,
            Instant nextInterviewAt, Instant nextReminderAt, boolean reminderOverdue, Instant createdAt) {
    }

    public record StatusChangeResponse(ApplicationStatus from, ApplicationStatus to, Instant at, String note) {
    }

    public record ApplicationDetail(ApplicationResponse application, List<StatusChangeResponse> history,
            List<InterviewResponse> interviews, List<ReminderResponse> reminders) {
    }

    public record Board(Map<ApplicationStatus, List<ApplicationResponse>> columns) {
    }
}
