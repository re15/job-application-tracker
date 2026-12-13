package com.jobtracker.reminder;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class ReminderDtos {

    private ReminderDtos() {
    }

    public record ReminderRequest(@NotNull Instant dueAt, @NotBlank @Size(max = 300) String message) {
    }

    public record ReminderResponse(Long id, Long applicationId, String company, String roleTitle, Instant dueAt,
            String message, boolean done, boolean automatic, boolean overdue, Instant emailedAt) {
    }
}
