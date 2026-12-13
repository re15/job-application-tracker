package com.jobtracker.google;

import com.fasterxml.jackson.databind.JsonNode;
import com.jobtracker.common.ExternalServiceException;
import com.jobtracker.config.AppProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Thin client for Google's OAuth 2.0 token endpoint and Calendar v3 events API. */
@Component
public class GoogleCalendarClient {

    private final RestClient http;
    private final AppProperties.Google config;

    public GoogleCalendarClient(RestClient.Builder builder, AppProperties properties) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.http = builder.requestFactory(factory).build();
        this.config = properties.google();
    }

    public record Tokens(String accessToken, String refreshToken, Instant expiresAt) {
    }

    public record EventData(String summary, String description, String location, Instant start, Instant end) {
    }

    /** Thrown when Google says the event no longer exists (deleted by the user in Google Calendar). */
    public static class EventGoneException extends RuntimeException {
        EventGoneException() {
            super("Event no longer exists");
        }
    }

    /** Thrown when the refresh token was revoked; the connection must be removed. */
    public static class RevokedException extends RuntimeException {
        RevokedException() {
            super("Google access was revoked");
        }
    }

    public Tokens exchangeCode(String code, String codeVerifier) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("code_verifier", codeVerifier);
        form.add("redirect_uri", config.redirectUri());
        return tokenRequest(form, null);
    }

    public Tokens refresh(String refreshToken) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        return tokenRequest(form, refreshToken);
    }

    private Tokens tokenRequest(MultiValueMap<String, String> form, String existingRefresh) {
        form.add("client_id", config.clientId());
        form.add("client_secret", config.clientSecret());
        try {
            JsonNode body = http.post().uri(config.tokenUrl()).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().body(JsonNode.class);
            if (body == null || !body.hasNonNull("access_token")) {
                throw new ExternalServiceException("Google returned an unexpected token response");
            }
            String refresh = body.hasNonNull("refresh_token") ? body.get("refresh_token").asText() : existingRefresh;
            long expiresIn = body.path("expires_in").asLong(3600);
            return new Tokens(body.get("access_token").asText(), refresh, Instant.now().plusSeconds(expiresIn - 60));
        } catch (HttpClientErrorException e) {
            if (e.getResponseBodyAsString().contains("invalid_grant")) {
                throw new RevokedException();
            }
            throw new ExternalServiceException("Google rejected the token request (" + e.getStatusCode().value() + ")");
        } catch (RestClientException e) {
            throw new ExternalServiceException("Google is not reachable right now");
        }
    }

    public String email(String accessToken) {
        try {
            JsonNode body = http.get().uri(config.userinfoUrl()).headers(h -> h.setBearerAuth(accessToken))
                    .retrieve().body(JsonNode.class);
            return body == null ? null : body.path("email").asText(null);
        } catch (RestClientException e) {
            return null; // only used for display
        }
    }

    public String insertEvent(String accessToken, EventData event) {
        JsonNode created = call(() -> http.post().uri(config.apiUrl() + "/calendar/v3/calendars/primary/events")
                .headers(h -> h.setBearerAuth(accessToken)).contentType(MediaType.APPLICATION_JSON)
                .body(eventBody(event)).retrieve().body(JsonNode.class));
        if (created == null || !created.hasNonNull("id")) {
            throw new ExternalServiceException("Google Calendar returned an unexpected response");
        }
        return created.get("id").asText();
    }

    public void updateEvent(String accessToken, String eventId, EventData event) {
        call(() -> http.put().uri(config.apiUrl() + "/calendar/v3/calendars/primary/events/{id}", eventId)
                .headers(h -> h.setBearerAuth(accessToken)).contentType(MediaType.APPLICATION_JSON)
                .body(eventBody(event)).retrieve().body(JsonNode.class));
    }

    public void deleteEvent(String accessToken, String eventId) {
        try {
            call(() -> http.delete().uri(config.apiUrl() + "/calendar/v3/calendars/primary/events/{id}", eventId)
                    .headers(h -> h.setBearerAuth(accessToken)).retrieve().toBodilessEntity());
        } catch (EventGoneException ignored) {
            // already gone: nothing to do
        }
    }

    public void revoke(String token) {
        try {
            http.post().uri(config.revokeUrl()).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body("token=" + token).retrieve().toBodilessEntity();
        } catch (RestClientException ignored) {
            // best effort: the connection is removed locally either way
        }
    }

    private static Map<String, Object> eventBody(EventData e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("summary", e.summary());
        body.put("description", e.description());
        if (e.location() != null) {
            body.put("location", e.location());
        }
        body.put("start", Map.of("dateTime", e.start().toString()));
        body.put("end", Map.of("dateTime", e.end().toString()));
        body.put("reminders", Map.of("useDefault", false,
                "overrides", List.of(Map.of("method", "popup", "minutes", 30))));
        body.put("source", Map.of("title", "Job Application Tracker", "url", "https://github.com/re15/job-application-tracker"));
        return body;
    }

    private static <T> T call(java.util.function.Supplier<T> request) {
        try {
            return request.get();
        } catch (HttpClientErrorException e) {
            HttpStatusCode status = e.getStatusCode();
            if (status.value() == 404 || status.value() == 410) {
                throw new EventGoneException();
            }
            if (status.value() == 401) {
                throw new RevokedException();
            }
            throw new ExternalServiceException("Google Calendar rejected the request (" + status.value() + ")");
        } catch (RestClientException e) {
            throw new ExternalServiceException("Google Calendar is not reachable right now");
        }
    }
}
