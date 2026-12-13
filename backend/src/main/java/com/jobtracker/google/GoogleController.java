package com.jobtracker.google;

import com.jobtracker.auth.AuthUtils;
import com.jobtracker.config.AppProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

@RestController
@RequestMapping("/api/integrations/google")
@Tag(name = "Google Calendar")
public class GoogleController {

    private static final Logger log = LoggerFactory.getLogger(GoogleController.class);

    private final GoogleCalendarService google;
    private final String publicUrl;

    public GoogleController(GoogleCalendarService google, AppProperties properties) {
        this.google = google;
        this.publicUrl = properties.publicUrl();
    }

    @GetMapping
    @Operation(summary = "Whether sync is available on this server and connected for this user")
    public GoogleCalendarService.Status status(@AuthenticationPrincipal Jwt jwt) {
        return google.status(AuthUtils.userId(jwt));
    }

    @PostMapping("/connect")
    @Operation(summary = "Start OAuth 2.0 (PKCE): returns the Google consent URL to open")
    public Map<String, String> connect(@AuthenticationPrincipal Jwt jwt) {
        return Map.of("url", google.authorizationUrl(AuthUtils.userId(jwt)));
    }

    @GetMapping("/callback")
    @Operation(summary = "OAuth redirect target (called by Google, not by the app)")
    public ResponseEntity<Void> callback(@RequestParam(required = false) String code,
            @RequestParam(required = false) String state, @RequestParam(required = false) String error) {
        String result;
        if (error != null || code == null) {
            result = "denied";
        } else {
            try {
                google.syncUpcoming(google.completeAuthorization(state, code));
                result = "connected";
            } catch (RuntimeException ex) {
                log.warn("Google connection failed: {}", ex.getMessage());
                result = "failed";
            }
        }
        URI back = UriComponentsBuilder.fromUriString(publicUrl).path("/settings").queryParam("google", result)
                .build().toUri();
        return ResponseEntity.status(HttpStatus.FOUND).location(back).build();
    }

    @PostMapping("/sync")
    @Operation(summary = "Push all upcoming interviews to Google Calendar now")
    public Map<String, Integer> sync(@AuthenticationPrincipal Jwt jwt) {
        return Map.of("synced", google.syncUpcoming(AuthUtils.userId(jwt)));
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Disconnect and revoke Google access")
    public void disconnect(@AuthenticationPrincipal Jwt jwt) {
        google.disconnect(AuthUtils.userId(jwt));
    }
}
