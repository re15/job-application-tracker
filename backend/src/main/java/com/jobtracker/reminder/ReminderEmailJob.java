package com.jobtracker.reminder;

import com.jobtracker.config.AppProperties;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Emails due reminders once a minute, one email per user listing everything that came due.
 *
 * <p>Rows are claimed with {@code FOR UPDATE SKIP LOCKED} and marked as emailed in the same statement,
 * so several app instances never send the same reminder twice. If sending fails, the claim is
 * released and the reminder is retried on the next run. Does nothing unless SMTP is configured.
 */
@Component
@ConditionalOnProperty(prefix = "app.reminders", name = "scheduler-enabled", havingValue = "true")
public class ReminderEmailJob {

    private static final Logger log = LoggerFactory.getLogger(ReminderEmailJob.class);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm 'UTC'")
            .withZone(ZoneOffset.UTC);

    static final String CLAIM_SQL = """
            UPDATE reminders r SET emailed_at = now()
            FROM users u, applications a
            WHERE r.id IN (
                SELECT id FROM reminders
                WHERE NOT done AND emailed_at IS NULL AND due_at <= :now
                ORDER BY due_at
                LIMIT 200
                FOR UPDATE SKIP LOCKED)
              AND u.id = r.owner_id AND a.id = r.application_id AND u.email_reminders
            RETURNING r.id, r.due_at, r.message, u.email, u.display_name, a.company, a.role_title
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectProvider<JavaMailSender> mailSender;
    private final String mailHost;
    private final String fromAddress;
    private final String publicUrl;

    public ReminderEmailJob(NamedParameterJdbcTemplate jdbc, ObjectProvider<JavaMailSender> mailSender,
            @Value("${spring.mail.host:}") String mailHost, AppProperties properties) {
        this.jdbc = jdbc;
        this.mailSender = mailSender;
        this.mailHost = mailHost;
        this.fromAddress = properties.reminders().fromAddress();
        this.publicUrl = properties.publicUrl();
    }

    record Due(long id, Instant dueAt, String message, String email, String name, String company, String role) {
    }

    @Scheduled(fixedDelayString = "${app.reminders.interval-ms}", initialDelay = 30_000)
    public void run() {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null || mailHost == null || mailHost.isBlank()) {
            return; // reminders still show in the app
        }
        sendDue(sender, Instant.now());
    }

    @Transactional
    public int sendDue(JavaMailSender sender, Instant now) {
        List<Due> due = jdbc.query(CLAIM_SQL, Map.of("now", Timestamp.from(now)), (rs, i) -> new Due(rs.getLong("id"),
                rs.getTimestamp("due_at").toInstant(), rs.getString("message"), rs.getString("email"),
                rs.getString("display_name"), rs.getString("company"), rs.getString("role_title")));
        Map<String, List<Due>> byUser = new LinkedHashMap<>();
        due.forEach(d -> byUser.computeIfAbsent(d.email(), k -> new ArrayList<>()).add(d));
        int sent = 0;
        for (var entry : byUser.entrySet()) {
            List<Due> items = entry.getValue();
            try {
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(fromAddress);
                message.setTo(entry.getKey());
                message.setSubject(items.size() == 1 ? "Reminder: " + items.get(0).message()
                        : items.size() + " job search reminders");
                StringBuilder body = new StringBuilder("Hi " + items.get(0).name() + ",\n\n");
                for (Due d : items) {
                    body.append("• ").append(d.message()).append("\n  ").append(d.role()).append(" at ")
                            .append(d.company()).append(" · due ").append(WHEN.format(d.dueAt())).append("\n");
                }
                body.append("\nOpen your board: ").append(publicUrl).append("\n\n— Job Application Tracker");
                message.setText(body.toString());
                sender.send(message);
                sent += items.size();
            } catch (RuntimeException ex) {
                log.warn("Could not email {} reminder(s); will retry: {}", items.size(), ex.getMessage());
                jdbc.update("UPDATE reminders SET emailed_at = NULL WHERE id IN (:ids)",
                        Map.of("ids", items.stream().map(Due::id).toList()));
            }
        }
        if (sent > 0) {
            log.info("Emailed {} reminder(s)", sent);
        }
        return sent;
    }
}
