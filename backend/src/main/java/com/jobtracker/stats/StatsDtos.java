package com.jobtracker.stats;

import com.jobtracker.application.ApplicationStatus;
import com.jobtracker.application.Source;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class StatsDtos {

    private StatsDtos() {
    }

    /**
     * Rates are fractions (0..1) or null when there is nothing to divide by yet.
     *
     * @param applied        applications that were sent (everything except never-applied Saved ones)
     * @param responded      applied applications that got any answer (interview, offer or rejection)
     * @param interviewed    applied applications that reached the interview stage at some point
     * @param offers         applications that reached an offer
     * @param medianDaysToResponse median days from applying to the first answer
     */
    public record Overview(Map<ApplicationStatus, Long> byStatus, long total, long applied, long responded,
            long interviewed, long offers, Double responseRate, Double interviewRate, Double offerRate,
            Double medianDaysToResponse, long awaitingReply, long staleApplications, long upcomingInterviews,
            long overdueReminders, long appliedThisWeek, long appliedLastWeek) {
    }

    public record SourceStat(Source source, long applied, long interviewed, long offers, Double interviewRate) {
    }

    public record WeekStat(LocalDate weekStart, long applied, long interviews) {
    }

    public record Stats(Overview overview, List<SourceStat> bySource, List<WeekStat> weekly) {
    }
}
