package com.jobtracker.google;

import com.jobtracker.application.ApplicationRepository;
import com.jobtracker.application.JobApplication;
import com.jobtracker.common.BadRequestException;
import com.jobtracker.common.ExternalServiceException;
import com.jobtracker.config.AppProperties;
import com.jobtracker.interview.Interview;
import com.jobtracker.interview.InterviewRepository;
import com.jobtracker.interview.InterviewService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Optional Google Calendar sync using OAuth 2.0 authorization code flow with PKCE.
 *
 * <ul>
 *   <li>The one-time {@code state} and PKCE verifier are stored server-side for 10 minutes, so the
 *       unauthenticated callback can safely identify the user and can only be used once.</li>
 *   <li>Only the {@code calendar.events} scope is requested (no access to other calendar data).</li>
 *   <li>Tokens are encrypted with {@link TokenCipher}; access tokens are refreshed on demand.</li>
 * </ul>
 */
@Service
public class GoogleCalendarService {

    private static final Logger log = LoggerFactory.getLogger(GoogleCalendarService.class);
    static final String SCOPE = "openid email https://www.googleapis.com/auth/calendar.events";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AppProperties.Google config;
    private final GoogleCalendarClient client;
    private final GoogleConnectionRepository connections;
    private final InterviewRepository interviews;
    private final ApplicationRepository applications;
    private final TokenCipher cipher;
    private final NamedParameterJdbcTemplate jdbc;

    public GoogleCalendarService(AppProperties properties, GoogleCalendarClient client,
            GoogleConnectionRepository connections, InterviewRepository interviews, ApplicationRepository applications,
            TokenCipher cipher, NamedParameterJdbcTemplate jdbc) {
        this.config = properties.google();
        this.client = client;
        this.connections = connections;
        this.interviews = interviews;
        this.applications = applications;
        this.cipher = cipher;
        this.jdbc = jdbc;
    }

    public record Status(boolean available, boolean connected, String googleEmail, Instant connectedAt) {
    }

    public boolean available() {
        return config.enabled();
    }

    @Transactional(readOnly = true)
    public Status status(Long userId) {
        Optional<GoogleConnection> c = connections.findById(userId);
        return new Status(available(), c.isPresent(), c.map(GoogleConnection::getGoogleEmail).orElse(null),
                c.map(GoogleConnection::getConnectedAt).orElse(null));
    }

    /** Returns the Google consent URL the browser should be sent to. */
    @Transactional
    public String authorizationUrl(Long userId) {
        requireAvailable();
        String state = random(32);
        String verifier = random(48);
        jdbc.update("DELETE FROM oauth_states WHERE expires_at < now() OR user_id = :user", Map.of("user", userId));
        jdbc.update("INSERT INTO oauth_states (state, user_id, code_verifier, expires_at) "
                + "VALUES (:state, :user, :verifier, :expires)", Map.of("state", state, "user", userId,
                "verifier", verifier, "expires", Timestamp.from(Instant.now().plusSeconds(600))));
        return UriComponentsBuilder.fromUriString(config.authUrl())
                .queryParam("client_id", config.clientId())
                .queryParam("redirect_uri", config.redirectUri())
                .queryParam("response_type", "code")
                .queryParam("scope", SCOPE)
                .queryParam("access_type", "offline")
                .queryParam("prompt", "consent")
                .queryParam("include_granted_scopes", "true")
                .queryParam("state", state)
                .queryParam("code_challenge", challenge(verifier))
                .queryParam("code_challenge_method", "S256")
                .encode().build().toUriString();
    }

    /** Completes the flow. The state is deleted as it is read, so a replayed callback fails. */
    @Transactional
    public Long completeAuthorization(String state, String code) {
        requireAvailable();
        List<Map<String, Object>> rows = jdbc.queryForList("DELETE FROM oauth_states WHERE state = :state "
                + "AND expires_at > now() RETURNING user_id, code_verifier", Map.of("state", state == null ? "" : state));
        if (rows.isEmpty()) {
            throw new BadRequestException("This Google sign-in link has expired. Please try connecting again.");
        }
        Long userId = ((Number) rows.get(0).get("user_id")).longValue();
        GoogleCalendarClient.Tokens tokens = client.exchangeCode(code, (String) rows.get(0).get("code_verifier"));
        if (tokens.refreshToken() == null) {
            throw new ExternalServiceException("Google did not return a refresh token; please try again");
        }
        GoogleConnection c = connections.findById(userId).orElseGet(GoogleConnection::new);
        c.setUserId(userId);
        c.setRefreshTokenEnc(cipher.encrypt(tokens.refreshToken()));
        c.setAccessTokenEnc(cipher.encrypt(tokens.accessToken()));
        c.setAccessExpiresAt(tokens.expiresAt());
        c.setGoogleEmail(client.email(tokens.accessToken()));
        c.setConnectedAt(Instant.now());
        connections.save(c);
        log.info("User {} connected Google Calendar", userId);
        return userId;
    }

    @Transactional
    public void disconnect(Long userId) {
        connections.findById(userId).ifPresent(c -> {
            client.revoke(cipher.decrypt(c.getRefreshTokenEnc()));
            connections.delete(c);
        });
        jdbc.update("UPDATE interviews SET google_event_id = NULL, calendar_sync_error = NULL WHERE owner_id = :user",
                Map.of("user", userId));
    }

    /** Pushes every upcoming interview; returns how many were synced. */
    public int syncUpcoming(Long userId) {
        requireConnected(userId);
        int synced = 0;
        for (Interview i : interviews.findByOwnerIdAndStartsAtAfterOrderByStartsAtAsc(userId, Instant.now())) {
            if (sync(userId, i.getId())) {
                synced++;
            }
        }
        return synced;
    }

    /** Creates or updates the Google event for one interview. Never throws: failures are stored on the row. */
    public boolean sync(Long userId, Long interviewId) {
        if (!available() || !connections.existsById(userId)) {
            return false;
        }
        Optional<Interview> found = interviews.findById(interviewId);
        if (found.isEmpty()) {
            return false;
        }
        Interview interview = found.get();
        JobApplication app = applications.findById(interview.getApplicationId()).orElse(null);
        if (app == null) {
            return false;
        }
        var ics = InterviewService.toEvent(interview, app);
        var data = new GoogleCalendarClient.EventData(ics.summary(), ics.description(), ics.location(), ics.start(),
                ics.end());
        try {
            String token = accessToken(userId);
            if (interview.getGoogleEventId() != null) {
                try {
                    client.updateEvent(token, interview.getGoogleEventId(), data);
                } catch (GoogleCalendarClient.EventGoneException gone) {
                    interview.setGoogleEventId(client.insertEvent(token, data)); // deleted in Google: recreate
                }
            } else {
                interview.setGoogleEventId(client.insertEvent(token, data));
            }
            interview.setCalendarSyncError(null);
            interviews.save(interview);
            return true;
        } catch (GoogleCalendarClient.RevokedException revoked) {
            log.info("Google access revoked for user {}; removing connection", userId);
            connections.deleteById(userId);
            interview.setCalendarSyncError("Google Calendar was disconnected");
        } catch (RuntimeException ex) {
            log.warn("Calendar sync failed for interview {}: {}", interviewId, ex.getMessage());
            interview.setCalendarSyncError(truncate(ex.getMessage()));
        }
        interviews.save(interview);
        return false;
    }

    public void deleteEvent(Long userId, String googleEventId) {
        if (!available() || !connections.existsById(userId)) {
            return;
        }
        try {
            client.deleteEvent(accessToken(userId), googleEventId);
        } catch (RuntimeException ex) {
            log.warn("Could not delete Google event: {}", ex.getMessage());
        }
    }

    String accessToken(Long userId) {
        GoogleConnection c = connections.findById(userId)
                .orElseThrow(() -> new BadRequestException("Google Calendar is not connected"));
        if (c.getAccessTokenEnc() != null && c.getAccessExpiresAt() != null
                && c.getAccessExpiresAt().isAfter(Instant.now())) {
            return cipher.decrypt(c.getAccessTokenEnc());
        }
        GoogleCalendarClient.Tokens fresh = client.refresh(cipher.decrypt(c.getRefreshTokenEnc()));
        c.setAccessTokenEnc(cipher.encrypt(fresh.accessToken()));
        c.setAccessExpiresAt(fresh.expiresAt());
        if (fresh.refreshToken() != null) {
            c.setRefreshTokenEnc(cipher.encrypt(fresh.refreshToken()));
        }
        connections.save(c);
        return fresh.accessToken();
    }

    private void requireAvailable() {
        if (!available()) {
            throw new BadRequestException("Google Calendar sync is not configured on this server "
                    + "(set GOOGLE_CLIENT_ID and GOOGLE_CLIENT_SECRET)");
        }
    }

    private void requireConnected(Long userId) {
        requireAvailable();
        if (!connections.existsById(userId)) {
            throw new BadRequestException("Google Calendar is not connected");
        }
    }

    static String challenge(String verifier) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String random(int bytes) {
        byte[] b = new byte[bytes];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static String truncate(String s) {
        if (s == null) {
            return "Sync failed";
        }
        return s.length() > 300 ? s.substring(0, 300) : s;
    }
}
