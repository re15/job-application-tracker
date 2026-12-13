package com.jobtracker.interview;

import com.jobtracker.application.ApplicationDtos.StatusRequest;
import com.jobtracker.application.ApplicationRepository;
import com.jobtracker.application.ApplicationService;
import com.jobtracker.application.ApplicationStatus;
import com.jobtracker.application.JobApplication;
import com.jobtracker.calendar.IcsWriter;
import com.jobtracker.common.NotFoundException;
import com.jobtracker.interview.InterviewDtos.InterviewRequest;
import com.jobtracker.interview.InterviewDtos.InterviewResponse;
import com.jobtracker.reminder.Reminder;
import com.jobtracker.reminder.ReminderRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InterviewService {

    private final InterviewRepository interviews;
    private final ApplicationRepository applications;
    private final ReminderRepository reminders;
    private final ApplicationEventPublisher events;
    private ApplicationService applicationService;

    public InterviewService(InterviewRepository interviews, ApplicationRepository applications,
            ReminderRepository reminders, ApplicationEventPublisher events) {
        this.interviews = interviews;
        this.applications = applications;
        this.reminders = reminders;
        this.events = events;
    }

    @Autowired
    void setApplicationService(@Lazy ApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @Transactional(readOnly = true)
    public List<InterviewResponse> forApplication(Long ownerId, Long applicationId) {
        JobApplication app = application(ownerId, applicationId);
        return interviews.findByApplicationIdOrderByStartsAtAsc(applicationId).stream()
                .map(i -> map(i, app)).toList();
    }

    @Transactional(readOnly = true)
    public List<InterviewResponse> upcoming(Long ownerId, int days) {
        Instant now = Instant.now();
        return mapAll(ownerId, interviews.findByOwnerIdAndStartsAtBetweenOrderByStartsAtAsc(ownerId,
                now.minus(Duration.ofHours(2)), now.plus(Duration.ofDays(days))));
    }

    /**
     * Schedules an interview. If the application is still Saved or Applied it moves to Interview
     * (recorded in its history), and a "send a thank-you note" reminder is added for a few hours after.
     */
    @Transactional
    public InterviewResponse create(Long ownerId, Long applicationId, InterviewRequest request) {
        JobApplication app = application(ownerId, applicationId);
        if (app.getStatus() == ApplicationStatus.SAVED || app.getStatus() == ApplicationStatus.APPLIED) {
            applicationService.move(ownerId, applicationId,
                    new StatusRequest(ApplicationStatus.INTERVIEW, "Interview scheduled", null));
        }
        Interview interview = new Interview();
        interview.setApplicationId(applicationId);
        interview.setOwnerId(ownerId);
        apply(interview, request);
        interviews.save(interview);
        reminders.save(new Reminder(applicationId, ownerId, interview.endsAt().plus(Duration.ofHours(3)),
                "Send a thank-you note to " + (interview.getInterviewer() != null ? interview.getInterviewer()
                        : app.getCompany()) + " after the " + label(interview.getKind()) + " interview", true));
        events.publishEvent(new InterviewChangedEvent(ownerId, interview.getId(), null));
        return map(interview, app);
    }

    @Transactional
    public InterviewResponse update(Long ownerId, Long id, InterviewRequest request) {
        Interview interview = find(ownerId, id);
        apply(interview, request);
        events.publishEvent(new InterviewChangedEvent(ownerId, id, null));
        return map(interview, application(ownerId, interview.getApplicationId()));
    }

    @Transactional
    public void delete(Long ownerId, Long id) {
        Interview interview = find(ownerId, id);
        interviews.delete(interview);
        if (interview.getGoogleEventId() != null) {
            events.publishEvent(new InterviewChangedEvent(ownerId, id, interview.getGoogleEventId()));
        }
    }

    @Transactional(readOnly = true)
    public String ics(Long ownerId, Long id) {
        Interview interview = find(ownerId, id);
        JobApplication app = application(ownerId, interview.getApplicationId());
        return IcsWriter.calendar("Interview", List.of(toEvent(interview, app)));
    }

    public static IcsWriter.Event toEvent(Interview i, JobApplication app) {
        String description = app.getRoleTitle() + " at " + app.getCompany()
                + (i.getInterviewer() != null ? "\nWith: " + i.getInterviewer() : "")
                + (app.getJobUrl() != null ? "\nJob posting: " + app.getJobUrl() : "")
                + (i.getNotes() != null ? "\n\n" + i.getNotes() : "");
        return new IcsWriter.Event("interview-" + i.getId() + "@job-application-tracker", i.getStartsAt(), i.endsAt(),
                summary(i, app), i.getLocation(), description, i.getCreatedAt() == null ? Instant.now() : i.getCreatedAt());
    }

    public static String summary(Interview i, JobApplication app) {
        return (i.getOutcome() == Outcome.CANCELLED ? "[Cancelled] " : "") + "Interview: " + app.getCompany()
                + " (" + label(i.getKind()) + ")";
    }

    static String label(InterviewKind kind) {
        String s = kind.name().replace('_', ' ').toLowerCase(Locale.ROOT);
        return s;
    }

    private static void apply(Interview i, InterviewRequest r) {
        i.setStartsAt(r.startsAt());
        i.setDurationMinutes(r.durationMinutes() == null ? 60 : r.durationMinutes());
        i.setKind(r.kind());
        i.setLocation(blankToNull(r.location()));
        i.setInterviewer(blankToNull(r.interviewer()));
        i.setNotes(blankToNull(r.notes()));
        if (r.outcome() != null) {
            i.setOutcome(r.outcome());
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    public Interview find(Long ownerId, Long id) {
        return interviews.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new NotFoundException("Interview " + id + " not found"));
    }

    private JobApplication application(Long ownerId, Long applicationId) {
        return applications.findByIdAndOwnerId(applicationId, ownerId)
                .orElseThrow(() -> new NotFoundException("Application " + applicationId + " not found"));
    }

    public List<InterviewResponse> mapAll(Long ownerId, List<Interview> list) {
        Map<Long, JobApplication> apps = new HashMap<>();
        applications.findAllById(list.stream().map(Interview::getApplicationId).distinct().toList())
                .forEach(a -> apps.put(a.getId(), a));
        return list.stream().map(i -> map(i, apps.get(i.getApplicationId()))).toList();
    }

    static InterviewResponse map(Interview i, JobApplication app) {
        return new InterviewResponse(i.getId(), i.getApplicationId(), app.getCompany(), app.getRoleTitle(),
                i.getStartsAt(), i.getDurationMinutes(), i.getKind(), i.getLocation(), i.getInterviewer(), i.getNotes(),
                i.getOutcome(), i.getGoogleEventId() != null, i.getCalendarSyncError());
    }
}
