package com.jobtracker.application;

import com.jobtracker.application.ApplicationDtos.ApplicationDetail;
import com.jobtracker.application.ApplicationDtos.ApplicationRequest;
import com.jobtracker.application.ApplicationDtos.ApplicationResponse;
import com.jobtracker.application.ApplicationDtos.Board;
import com.jobtracker.application.ApplicationDtos.StatusChangeResponse;
import com.jobtracker.application.ApplicationDtos.StatusRequest;
import com.jobtracker.auth.AuthService;
import com.jobtracker.auth.User;
import com.jobtracker.common.NotFoundException;
import com.jobtracker.interview.InterviewChangedEvent;
import com.jobtracker.interview.InterviewRepository;
import com.jobtracker.interview.InterviewService;
import com.jobtracker.reminder.Reminder;
import com.jobtracker.reminder.ReminderRepository;
import com.jobtracker.reminder.ReminderService;
import jakarta.persistence.criteria.Predicate;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApplicationService {

    /** An application still in APPLIED after this long probably won't get a reply. */
    public static final Duration STALE_AFTER = Duration.ofDays(21);
    private static final double POSITION_STEP = 1024;

    private final ApplicationRepository applications;
    private final StatusChangeRepository history;
    private final InterviewRepository interviews;
    private final ReminderRepository reminders;
    private final InterviewService interviewService;
    private final ReminderService reminderService;
    private final AuthService authService;
    private final NamedParameterJdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @Autowired
    public ApplicationService(ApplicationRepository applications, StatusChangeRepository history,
            InterviewRepository interviews, ReminderRepository reminders, InterviewService interviewService,
            ReminderService reminderService, AuthService authService, NamedParameterJdbcTemplate jdbc,
            ApplicationEventPublisher events) {
        this(applications, history, interviews, reminders, interviewService, reminderService, authService, jdbc,
                events, Clock.systemUTC());
    }

    ApplicationService(ApplicationRepository applications, StatusChangeRepository history,
            InterviewRepository interviews, ReminderRepository reminders, InterviewService interviewService,
            ReminderService reminderService, AuthService authService, NamedParameterJdbcTemplate jdbc,
            ApplicationEventPublisher events, Clock clock) {
        this.applications = applications;
        this.history = history;
        this.interviews = interviews;
        this.reminders = reminders;
        this.interviewService = interviewService;
        this.reminderService = reminderService;
        this.authService = authService;
        this.jdbc = jdbc;
        this.events = events;
        this.clock = clock;
    }

    public record Filter(String q, ApplicationStatus status, Source source, WorkMode workMode, Integer minPriority,
            Boolean staleOnly) {
    }

    // ---------------- queries ----------------

    @Transactional(readOnly = true)
    public List<ApplicationResponse> list(Long ownerId, Filter filter, Sort sort) {
        List<JobApplication> found = applications.findAll(spec(ownerId, filter), sort);
        Mapper mapper = mapper(ownerId);
        return found.stream().map(mapper::map)
                .filter(a -> !Boolean.TRUE.equals(filter.staleOnly()) || a.stale())
                .toList();
    }

    @Transactional(readOnly = true)
    public Board board(Long ownerId, Filter filter) {
        Map<ApplicationStatus, List<ApplicationResponse>> columns = new EnumMap<>(ApplicationStatus.class);
        for (ApplicationStatus s : ApplicationStatus.values()) {
            columns.put(s, new ArrayList<>());
        }
        list(ownerId, new Filter(filter.q(), null, filter.source(), filter.workMode(), filter.minPriority(),
                filter.staleOnly()), Sort.by("boardPosition", "id"))
                .forEach(a -> columns.get(a.status()).add(a));
        return new Board(columns);
    }

    @Transactional(readOnly = true)
    public ApplicationDetail detail(Long ownerId, Long id) {
        JobApplication app = find(ownerId, id);
        List<StatusChangeResponse> changes = history.findByApplicationIdOrderByChangedAtAscIdAsc(id).stream()
                .map(c -> new StatusChangeResponse(c.getFromStatus(), c.getToStatus(), c.getChangedAt(), c.getNote()))
                .toList();
        return new ApplicationDetail(mapper(ownerId).map(app), changes,
                interviewService.forApplication(ownerId, id), reminderService.forApplication(ownerId, id));
    }

    // ---------------- commands ----------------

    @Transactional
    public ApplicationResponse create(Long ownerId, ApplicationRequest request) {
        User user = authService.get(ownerId);
        JobApplication app = new JobApplication();
        app.setOwnerId(ownerId);
        apply(app, request);
        ApplicationStatus status = request.status() == null ? ApplicationStatus.SAVED : request.status();
        app.setStatus(status);
        app.setBoardPosition(applications.minPosition(ownerId, status) - POSITION_STEP); // new cards go on top
        applications.save(app);
        recordChange(app, null, status, "Created", user);
        return mapper(ownerId).map(app);
    }

    @Transactional
    public ApplicationResponse update(Long ownerId, Long id, ApplicationRequest request) {
        JobApplication app = find(ownerId, id);
        apply(app, request);
        return mapper(ownerId).map(app);
    }

    /**
     * Moves a card: changes status (recorded in the history and running the {@link Workflow}) and/or
     * its position in the column. Fractional positions mean a drag-and-drop updates a single row.
     */
    @Transactional
    public ApplicationResponse move(Long ownerId, Long id, StatusRequest request) {
        JobApplication app = find(ownerId, id);
        ApplicationStatus from = app.getStatus();
        ApplicationStatus to = request.status();
        app.setBoardPosition(position(ownerId, to, request.beforeId(), id));
        if (from != to) {
            app.setStatus(to);
            app.setStatusChangedAt(clock.instant());
            recordChange(app, from, to, request.note(), authService.get(ownerId));
        }
        return mapper(ownerId).map(app);
    }

    @Transactional
    public void delete(Long ownerId, Long id) {
        JobApplication app = find(ownerId, id);
        interviews.findByApplicationIdOrderByStartsAtAsc(id).stream()
                .filter(i -> i.getGoogleEventId() != null)
                .forEach(i -> events.publishEvent(new InterviewChangedEvent(ownerId, i.getId(), i.getGoogleEventId())));
        applications.delete(app);
    }

    private void recordChange(JobApplication app, ApplicationStatus from, ApplicationStatus to, String note, User user) {
        history.save(new StatusChange(app.getId(), from, to, clock.instant(),
                note == null || note.isBlank() ? null : note.trim()));
        for (Workflow.Action action : Workflow.onStatusChange(from, to, app.getCompany(), app.getAppliedOn() != null,
                user.getFollowUpDays())) {
            if (action instanceof Workflow.SetAppliedDate) {
                app.setAppliedOn(LocalDate.now(clock));
            } else if (action instanceof Workflow.CreateReminder r) {
                reminders.save(new Reminder(app.getId(), app.getOwnerId(), clock.instant().plus(r.dueIn()),
                        r.message(), true));
            } else if (action instanceof Workflow.CloseAutomaticReminders) {
                reminders.findByApplicationIdAndDoneFalseAndAutomaticTrue(app.getId()).forEach(rem -> rem.setDone(true));
            }
        }
    }

    private double position(Long ownerId, ApplicationStatus column, Long beforeId, Long movingId) {
        if (beforeId == null || beforeId.equals(movingId)) {
            return applications.maxPosition(ownerId, column) + POSITION_STEP;
        }
        List<JobApplication> cards = applications.findByOwnerIdAndStatusOrderByBoardPositionAsc(ownerId, column)
                .stream().filter(a -> !a.getId().equals(movingId)).toList();
        for (int i = 0; i < cards.size(); i++) {
            if (cards.get(i).getId().equals(beforeId)) {
                double after = cards.get(i).getBoardPosition();
                double prev = i == 0 ? after - 2 * POSITION_STEP : cards.get(i - 1).getBoardPosition();
                return (prev + after) / 2;
            }
        }
        return applications.maxPosition(ownerId, column) + POSITION_STEP;
    }

    private static void apply(JobApplication app, ApplicationRequest r) {
        app.setCompany(r.company().trim());
        app.setRoleTitle(r.roleTitle().trim());
        app.setLocation(blankToNull(r.location()));
        app.setWorkMode(r.workMode());
        app.setSalaryMin(r.salaryMin());
        app.setSalaryMax(r.salaryMax());
        app.setSalaryCurrency(r.salaryCurrency() == null || r.salaryCurrency().isBlank() ? null
                : r.salaryCurrency().toUpperCase(Locale.ROOT));
        app.setJobUrl(blankToNull(r.jobUrl()));
        app.setSource(r.source() == null ? Source.OTHER : r.source());
        app.setPriority(r.priority() == null ? 2 : r.priority());
        app.setAppliedOn(r.appliedOn() != null ? r.appliedOn() : app.getAppliedOn());
        app.setContactName(blankToNull(r.contactName()));
        app.setContactEmail(blankToNull(r.contactEmail()));
        app.setNotes(blankToNull(r.notes()));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    public JobApplication find(Long ownerId, Long id) {
        return applications.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new NotFoundException("Application " + id + " not found"));
    }

    private static Specification<JobApplication> spec(Long ownerId, Filter f) {
        return (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("ownerId"), ownerId));
            if (f.status() != null) {
                p.add(cb.equal(root.get("status"), f.status()));
            }
            if (f.source() != null) {
                p.add(cb.equal(root.get("source"), f.source()));
            }
            if (f.workMode() != null) {
                p.add(cb.equal(root.get("workMode"), f.workMode()));
            }
            if (f.minPriority() != null) {
                p.add(cb.greaterThanOrEqualTo(root.get("priority"), f.minPriority()));
            }
            if (f.q() != null && !f.q().isBlank()) {
                String like = "%" + f.q().trim().toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                p.add(cb.or(
                        cb.like(cb.lower(root.get("company")), like, '\\'),
                        cb.like(cb.lower(root.get("roleTitle")), like, '\\'),
                        cb.like(cb.lower(cb.coalesce(root.get("location"), "")), like, '\\'),
                        cb.like(cb.lower(cb.coalesce(root.get("notes"), "")), like, '\\')));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
    }

    // ---------------- mapping ----------------

    Mapper mapper(Long ownerId) {
        Instant now = clock.instant();
        Map<Long, Instant> nextInterview = new HashMap<>();
        jdbc.query("""
                SELECT application_id, min(starts_at) AS next FROM interviews
                WHERE owner_id = :owner AND starts_at > :now AND outcome = 'PENDING' GROUP BY application_id
                """, Map.of("owner", ownerId, "now", Timestamp.from(now)),
                rs -> {
                    nextInterview.put(rs.getLong(1), rs.getTimestamp(2).toInstant());
                });
        Map<Long, Instant> nextReminder = new HashMap<>();
        jdbc.query("""
                SELECT application_id, min(due_at) AS next FROM reminders
                WHERE owner_id = :owner AND NOT done GROUP BY application_id
                """, Map.of("owner", ownerId), rs -> {
                    nextReminder.put(rs.getLong(1), rs.getTimestamp(2).toInstant());
                });
        return new Mapper(now, nextInterview, nextReminder);
    }

    record Mapper(Instant now, Map<Long, Instant> nextInterview, Map<Long, Instant> nextReminder) {
        ApplicationResponse map(JobApplication a) {
            long days = Duration.between(a.getStatusChangedAt(), now).toDays();
            boolean stale = a.getStatus() == ApplicationStatus.APPLIED
                    && Duration.between(a.getStatusChangedAt(), now).compareTo(STALE_AFTER) > 0;
            Instant reminder = nextReminder.get(a.getId());
            return new ApplicationResponse(a.getId(), a.getCompany(), a.getRoleTitle(), a.getLocation(), a.getWorkMode(),
                    a.getSalaryMin(), a.getSalaryMax(), a.getSalaryCurrency(), a.getJobUrl(), a.getSource(),
                    a.getStatus(), a.getPriority(), a.getAppliedOn(), a.getContactName(), a.getContactEmail(),
                    a.getNotes(), a.getBoardPosition(), a.getStatusChangedAt(), days, stale,
                    nextInterview.get(a.getId()), reminder, reminder != null && reminder.isBefore(now), a.getCreatedAt());
        }
    }
}
