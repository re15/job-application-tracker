package com.jobtracker.demo;

import com.jobtracker.application.ApplicationRepository;
import com.jobtracker.application.ApplicationStatus;
import com.jobtracker.application.JobApplication;
import com.jobtracker.application.Source;
import com.jobtracker.application.StatusChange;
import com.jobtracker.application.StatusChangeRepository;
import com.jobtracker.application.WorkMode;
import com.jobtracker.auth.User;
import com.jobtracker.auth.UserRepository;
import com.jobtracker.interview.Interview;
import com.jobtracker.interview.InterviewKind;
import com.jobtracker.interview.InterviewRepository;
import com.jobtracker.interview.Outcome;
import com.jobtracker.reminder.Reminder;
import com.jobtracker.reminder.ReminderRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seeds a demo account with a realistic, entirely fictional job search: ~10 weeks of applications in
 * every stage, status histories, past and upcoming interviews and reminders. Dates are relative to
 * startup, and the account is rebuilt on every start so a public demo always looks current.
 */
@Component
@ConditionalOnProperty(prefix = "app.demo", name = "enabled", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {

    public static final String DEMO_EMAIL = "demo@jobtracker.dev";
    public static final String DEMO_PASSWORD = "demo1234";
    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final UserRepository users;
    private final ApplicationRepository applications;
    private final StatusChangeRepository history;
    private final InterviewRepository interviews;
    private final ReminderRepository reminders;
    private final PasswordEncoder passwordEncoder;

    public DemoDataSeeder(UserRepository users, ApplicationRepository applications, StatusChangeRepository history,
            InterviewRepository interviews, ReminderRepository reminders, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.applications = applications;
        this.history = history;
        this.interviews = interviews;
        this.reminders = reminders;
        this.passwordEncoder = passwordEncoder;
    }

    /** How the story of one application unfolds. */
    enum Path { SAVED, WAITING, REJECTED, INTERVIEWING, REJECTED_AFTER_INTERVIEW, OFFER }

    record Seed(String company, String role, String location, WorkMode mode, Source source, Path path,
            int appliedDaysAgo, int replyAfterDays, Integer salaryMin, Integer salaryMax, int priority) {
    }

    static final List<Seed> SEEDS = List.of(
            new Seed("Northwind Labs", "Senior Backend Engineer (Java)", "Berlin", WorkMode.HYBRID, Source.REFERRAL,
                    Path.OFFER, 41, 6, 78000, 92000, 3),
            new Seed("Bluepeak Software", "Backend Engineer, Payments", "Amsterdam", WorkMode.HYBRID,
                    Source.LINKEDIN, Path.INTERVIEWING, 19, 5, 70000, 85000, 3),
            new Seed("Cobalt Analytics", "Java Developer", "Remote (EU)", WorkMode.REMOTE, Source.COMPANY_SITE,
                    Path.INTERVIEWING, 14, 4, 65000, 80000, 3),
            new Seed("Harbor Health Tech", "Software Engineer II", "Munich", WorkMode.ONSITE, Source.RECRUITER,
                    Path.INTERVIEWING, 24, 9, 68000, 78000, 2),
            new Seed("Lumen Mobility", "Full-Stack Engineer (Spring/React)", "Hamburg", WorkMode.HYBRID,
                    Source.REFERRAL, Path.INTERVIEWING, 9, 3, null, null, 2),
            new Seed("Quarry Data", "Platform Engineer", "Remote", WorkMode.REMOTE, Source.JOB_BOARD,
                    Path.REJECTED_AFTER_INTERVIEW, 52, 8, 72000, 88000, 2),
            new Seed("Tessellate", "Backend Developer", "Berlin", WorkMode.HYBRID, Source.LINKEDIN,
                    Path.REJECTED_AFTER_INTERVIEW, 45, 11, 60000, 72000, 2),
            new Seed("Orbit Retail Systems", "Senior Java Engineer", "Cologne", WorkMode.ONSITE, Source.RECRUITER,
                    Path.REJECTED_AFTER_INTERVIEW, 60, 5, 75000, 90000, 1),
            new Seed("Fjord Fintech", "Software Engineer, Ledger", "Remote (EU)", WorkMode.REMOTE, Source.JOB_BOARD,
                    Path.REJECTED, 33, 12, null, null, 2),
            new Seed("Granite Cloud", "Backend Engineer", "Frankfurt", WorkMode.HYBRID, Source.LINKEDIN,
                    Path.REJECTED, 48, 9, 66000, 76000, 1),
            new Seed("Pinecone Games", "Server Engineer (Java)", "Berlin", WorkMode.ONSITE, Source.COMPANY_SITE,
                    Path.REJECTED, 38, 4, null, null, 1),
            new Seed("Meridian Insurance", "Java Developer", "Düsseldorf", WorkMode.HYBRID, Source.JOB_BOARD,
                    Path.REJECTED, 64, 15, 58000, 68000, 1),
            new Seed("Saltwater Logistics", "Integration Engineer", "Bremen", WorkMode.HYBRID, Source.JOB_BOARD,
                    Path.REJECTED, 27, 7, null, null, 1),
            new Seed("Vantage Energy", "Software Engineer, Grid APIs", "Remote", WorkMode.REMOTE, Source.LINKEDIN,
                    Path.REJECTED, 21, 3, 64000, 74000, 2),
            new Seed("Alder & Finch", "Backend Engineer (Kotlin/Java)", "Leipzig", WorkMode.HYBRID, Source.JOB_BOARD,
                    Path.WAITING, 35, 0, null, null, 1),
            new Seed("Nimbus Travel", "Java Engineer", "Remote (EU)", WorkMode.REMOTE, Source.LINKEDIN,
                    Path.WAITING, 29, 0, 62000, 75000, 2),
            new Seed("Copperleaf Media", "Software Engineer", "Berlin", WorkMode.ONSITE, Source.COMPANY_SITE,
                    Path.WAITING, 23, 0, null, null, 1),
            new Seed("Brightline Edu", "Backend Developer", "Remote", WorkMode.REMOTE, Source.JOB_BOARD,
                    Path.WAITING, 12, 0, 55000, 65000, 2),
            new Seed("Kestrel Security", "Backend Engineer, Identity", "Munich", WorkMode.HYBRID, Source.LINKEDIN,
                    Path.WAITING, 8, 0, 74000, 86000, 3),
            new Seed("Atlas Robotics", "Software Engineer, Fleet Platform", "Stuttgart", WorkMode.ONSITE,
                    Source.JOB_BOARD, Path.WAITING, 6, 0, null, null, 2),
            new Seed("Riverbend Bank", "Java Engineer", "Frankfurt", WorkMode.HYBRID, Source.RECRUITER,
                    Path.WAITING, 4, 0, 70000, 82000, 2),
            new Seed("Sundial Health", "Backend Engineer", "Remote (EU)", WorkMode.REMOTE, Source.REFERRAL,
                    Path.WAITING, 2, 0, null, null, 3),
            new Seed("Opal Commerce", "Spring Boot Developer", "Hamburg", WorkMode.HYBRID, Source.LINKEDIN,
                    Path.WAITING, 1, 0, 60000, 70000, 1),
            new Seed("Trailhead Outdoors", "Senior Software Engineer", "Remote", WorkMode.REMOTE, Source.COMPANY_SITE,
                    Path.SAVED, 0, 0, 80000, 95000, 3),
            new Seed("Glasshouse AI", "Backend Engineer, Inference API", "Berlin", WorkMode.HYBRID, Source.LINKEDIN,
                    Path.SAVED, 0, 0, null, null, 2),
            new Seed("Redwood Civic Tech", "Java Developer", "Remote", WorkMode.REMOTE, Source.JOB_BOARD,
                    Path.SAVED, 0, 0, 58000, 66000, 2));

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        users.findByEmailIgnoreCase(DEMO_EMAIL).ifPresent(existing -> {
            users.delete(existing); // cascades to all demo data
            users.flush();
        });
        User user = new User(DEMO_EMAIL, passwordEncoder.encode(DEMO_PASSWORD), "Sam Demo",
                UUID.randomUUID().toString().replace("-", ""));
        users.save(user);

        Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        double[] position = new double[ApplicationStatus.values().length];
        for (Seed seed : SEEDS) {
            seed(user, seed, now, position);
        }
        log.info("Seeded demo account {} with {} applications", DEMO_EMAIL, SEEDS.size());
    }

    private void seed(User user, Seed s, Instant now, double[] position) {
        JobApplication app = new JobApplication();
        app.setOwnerId(user.getId());
        app.setCompany(s.company());
        app.setRoleTitle(s.role());
        app.setLocation(s.location());
        app.setWorkMode(s.mode());
        app.setSource(s.source());
        app.setPriority(s.priority());
        if (s.salaryMin() != null) {
            app.setSalaryMin(BigDecimal.valueOf(s.salaryMin()));
            app.setSalaryMax(BigDecimal.valueOf(s.salaryMax()));
            app.setSalaryCurrency("EUR");
        }
        app.setJobUrl("https://example.com/careers/" + s.company().toLowerCase().replaceAll("[^a-z]+", "-"));
        if (s.source() == Source.REFERRAL || s.source() == Source.RECRUITER) {
            String first = s.source() == Source.REFERRAL ? "Jordan" : "Alex";
            app.setContactName(first + " (" + (s.source() == Source.REFERRAL ? "referral" : "recruiter") + ")");
            app.setContactEmail(first.toLowerCase() + "@example.com");
        }

        Instant today = now.truncatedTo(ChronoUnit.DAYS);
        int minute = (s.company().length() * 7) % 50;
        Instant created = today.minus(Duration.ofDays(s.appliedDaysAgo() + 2L)).plus(Duration.ofHours(8))
                .plus(Duration.ofMinutes(minute));
        Instant applied = today.minus(Duration.ofDays(s.appliedDaysAgo())).plus(Duration.ofHours(9))
                .plus(Duration.ofMinutes(minute));
        if (applied.isAfter(now)) {
            applied = now.minus(Duration.ofHours(1));
        }
        Instant reply = applied.plus(Duration.ofDays(s.replyAfterDays())).plus(Duration.ofHours(5));

        ApplicationStatus finalStatus = switch (s.path()) {
            case SAVED -> ApplicationStatus.SAVED;
            case WAITING -> ApplicationStatus.APPLIED;
            case REJECTED, REJECTED_AFTER_INTERVIEW -> ApplicationStatus.REJECTED;
            case INTERVIEWING -> ApplicationStatus.INTERVIEW;
            case OFFER -> ApplicationStatus.OFFER;
        };
        app.setStatus(finalStatus);
        app.setCreatedAt(s.path() == Path.SAVED ? now.minus(Duration.ofDays(3)) : created);
        app.setBoardPosition(position[finalStatus.ordinal()] += 1024);
        if (s.path() != Path.SAVED) {
            app.setAppliedOn(LocalDate.ofInstant(applied, ZoneOffset.UTC));
        }
        app.setNotes(notes(s));
        app.setStatusChangedAt(app.getCreatedAt()); // fixed below once the history is known
        applications.save(app);

        Long id = app.getId();
        Instant last = app.getCreatedAt();
        history.save(new StatusChange(id, null, ApplicationStatus.SAVED, app.getCreatedAt(), "Created"));
        if (s.path() == Path.SAVED) {
            app.setStatusChangedAt(last);
            return;
        }
        history.save(new StatusChange(id, ApplicationStatus.SAVED, ApplicationStatus.APPLIED, applied, null));
        last = applied;
        Reminder followUp = reminders.save(new Reminder(id, user.getId(), applied.plus(Duration.ofDays(7)),
                "Follow up with " + s.company() + " if you haven't heard back", true));

        switch (s.path()) {
            case WAITING -> {
                // Older ones: the user already followed up once and set a second nudge.
                if (s.appliedDaysAgo() > 20) {
                    followUp.setDone(true);
                    reminders.save(new Reminder(id, user.getId(), today.plus(Duration.ofDays(1 + s.appliedDaysAgo() % 4))
                            .plus(Duration.ofHours(9)),
                            "Second follow-up, or close it out", false));
                }
            }
            case REJECTED -> {
                followUp.setDone(true);
                history.save(new StatusChange(id, ApplicationStatus.APPLIED, ApplicationStatus.REJECTED, reply,
                        "Automated rejection email"));
                last = reply;
            }
            case INTERVIEWING, REJECTED_AFTER_INTERVIEW, OFFER -> {
                followUp.setDone(true);
                history.save(new StatusChange(id, ApplicationStatus.APPLIED, ApplicationStatus.INTERVIEW, reply,
                        "Interview scheduled"));
                last = reply;
                Instant screen = reply.plus(Duration.ofDays(3)).truncatedTo(ChronoUnit.DAYS).plus(Duration.ofHours(8));
                interview(id, user, screen, 30, InterviewKind.PHONE_SCREEN, "Phone call", "Talent partner",
                        screen.isBefore(now) ? Outcome.PASSED : Outcome.PENDING,
                        "Walk through background; ask about team size and on-call.");
                Instant tech = screen.plus(Duration.ofDays(6)).plus(Duration.ofMinutes(90));
                if (s.path() == Path.INTERVIEWING) {
                    // Keep the upcoming technical round in the future, spread over the next week or so.
                    if (tech.isBefore(now)) {
                        interview(id, user, tech, 90, InterviewKind.TECHNICAL, "Video call", "Two backend engineers",
                                Outcome.PASSED, "Live coding: rate limiter. Went well.");
                        tech = now.truncatedTo(ChronoUnit.DAYS).plus(Duration.ofDays(2 + id % 6))
                                .plus(Duration.ofHours(7 + id % 4));
                        interview(id, user, tech, 60, InterviewKind.SYSTEM_DESIGN, "Video call",
                                "Engineering manager", Outcome.PENDING,
                                "Prepare: design a URL shortener / event pipeline. Review CAP and idempotency.");
                    } else {
                        interview(id, user, tech, 90, InterviewKind.TECHNICAL, "Video call", "Two backend engineers",
                                Outcome.PENDING, "Brush up on Spring transactions and SQL indexing.");
                    }
                    reminders.save(new Reminder(id, user.getId(), tech.minus(Duration.ofDays(1)),
                            "Prepare questions for " + s.company(), false));
                } else {
                    boolean offer = s.path() == Path.OFFER;
                    interview(id, user, tech, 90, InterviewKind.TECHNICAL, offer ? "On site" : "Video call",
                            "Two backend engineers", offer ? Outcome.PASSED : Outcome.FAILED,
                            offer ? "Pairing session on their codebase." : "Struggled with the concurrency question.");
                    Instant decided = tech.plus(Duration.ofDays(offer ? 9 : 4));
                    if (offer) {
                        Instant fin = tech.plus(Duration.ofDays(5));
                        interview(id, user, fin, 45, InterviewKind.FINAL, "On site", "Head of Engineering",
                                Outcome.PASSED, "Culture and expectations. Ask about learning budget.");
                        history.save(new StatusChange(id, ApplicationStatus.INTERVIEW, ApplicationStatus.OFFER,
                                decided, "Verbal offer, written offer to follow"));
                        reminders.save(new Reminder(id, user.getId(), today.plus(Duration.ofDays(1)).plus(Duration.ofHours(12)),
                                "Reply to the offer from " + s.company(), true));
                    } else {
                        history.save(new StatusChange(id, ApplicationStatus.INTERVIEW, ApplicationStatus.REJECTED,
                                decided, "Feedback: strong on APIs, wanted more distributed-systems depth"));
                    }
                    last = decided;
                }
            }
            default -> { }
        }
        app.setStatusChangedAt(last);
    }

    private void interview(Long appId, User user, Instant start, int minutes, InterviewKind kind, String location,
            String interviewer, Outcome outcome, String notes) {
        Interview i = new Interview();
        i.setApplicationId(appId);
        i.setOwnerId(user.getId());
        i.setStartsAt(start);
        i.setDurationMinutes(minutes);
        i.setKind(kind);
        i.setLocation(location);
        i.setInterviewer(interviewer);
        i.setOutcome(outcome);
        i.setNotes(notes);
        interviews.save(i);
    }

    private static String notes(Seed s) {
        return switch (s.path()) {
            case SAVED -> "Looks like a great fit. Tailor the CV towards " + s.role().toLowerCase() + ".";
            case OFFER -> "Team of 8, Java 21 + Spring Boot, Postgres, Kafka. Strong mentoring culture.";
            case INTERVIEWING -> "Stack: Java, Spring Boot, PostgreSQL. Recruiter mentioned a 4-stage process.";
            default -> null;
        };
    }
}
