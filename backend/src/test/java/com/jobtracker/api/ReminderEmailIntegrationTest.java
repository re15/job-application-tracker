package com.jobtracker.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.jobtracker.config.AppProperties;
import com.jobtracker.reminder.ReminderEmailJob;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.support.TransactionTemplate;

class ReminderEmailIntegrationTest extends ApiTestSupport {

    @Autowired
    NamedParameterJdbcTemplate jdbc;

    @Autowired
    AppProperties properties;

    @Autowired
    TransactionTemplate tx;

    private ReminderEmailJob job() {
        return new ReminderEmailJob(jdbc, new StaticListableBeanFactory().getBeanProvider(JavaMailSender.class),
                "smtp.test", properties);
    }

    @Test
    void dueRemindersAreEmailedExactlyOnceAndRetriedAfterAFailure() throws Exception {
        String email = "mail-" + System.nanoTime() + "@example.com";
        String auth = register(email);
        long app = createApplication(auth, "Mailer Inc");
        move(auth, app, "APPLIED"); // creates the automatic follow-up, due in 7 days
        Instant later = Instant.now().plusSeconds(8 * 86400);

        JavaMailSender failing = mock(JavaMailSender.class);
        doThrow(new MailSendException("SMTP down")).when(failing).send(any(SimpleMailMessage.class));
        Integer failed = tx.execute(s -> job().sendDue(failing, later));
        assertThat(failed).isZero();
        assertThat(emailedAt(app)).as("claim released for retry").isNull();

        JavaMailSender sender = mock(JavaMailSender.class);
        Integer sentCount = tx.execute(s -> job().sendDue(sender, later));
        assertThat(sentCount).isGreaterThanOrEqualTo(1);
        // Other tests share the database, so look only at this user's mail.
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender, org.mockito.Mockito.atLeastOnce()).send(sent.capture());
        var mine = sent.getAllValues().stream().filter(m -> email.equals(m.getTo()[0])).toList();
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).getText()).contains("Follow up with Mailer Inc");
        assertThat(emailedAt(app)).isNotNull();

        // Next run: nothing new to send.
        JavaMailSender again = mock(JavaMailSender.class);
        tx.execute(s -> job().sendDue(again, later));
        verify(again, times(0)).send(any(SimpleMailMessage.class));
    }

    private Object emailedAt(long applicationId) {
        return jdbc.queryForObject("SELECT emailed_at FROM reminders WHERE application_id = :id",
                Map.of("id", applicationId), Object.class);
    }
}
