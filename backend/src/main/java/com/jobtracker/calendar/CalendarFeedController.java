package com.jobtracker.calendar;

import com.jobtracker.application.ApplicationRepository;
import com.jobtracker.application.JobApplication;
import com.jobtracker.auth.AuthService;
import com.jobtracker.auth.AuthUtils;
import com.jobtracker.auth.User;
import com.jobtracker.auth.UserRepository;
import com.jobtracker.common.NotFoundException;
import com.jobtracker.config.AppProperties;
import com.jobtracker.interview.Interview;
import com.jobtracker.interview.InterviewRepository;
import com.jobtracker.interview.InterviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * A private, read-only iCalendar feed of the user's interviews. Subscribing to the URL in Google
 * Calendar, Outlook or Apple Calendar works with no OAuth setup at all; the secret token in the URL
 * can be rotated to revoke old subscriptions.
 */
@RestController
@Tag(name = "Calendar feed")
public class CalendarFeedController {

    private final UserRepository users;
    private final InterviewRepository interviews;
    private final ApplicationRepository applications;
    private final AuthService authService;
    private final String publicApiUrl;

    public CalendarFeedController(UserRepository users, InterviewRepository interviews,
            ApplicationRepository applications, AuthService authService, AppProperties properties) {
        this.users = users;
        this.interviews = interviews;
        this.applications = applications;
        this.authService = authService;
        this.publicApiUrl = properties.apiUrl().replaceAll("/+$", "");
    }

    @GetMapping(value = "/api/public/calendar/{token}.ics", produces = "text/calendar")
    @Operation(summary = "Subscribable interview calendar (secret URL, no login)")
    @Transactional(readOnly = true)
    public ResponseEntity<String> feed(@PathVariable String token) {
        User user = users.findByCalendarToken(token).orElseThrow(() -> new NotFoundException("Calendar not found"));
        List<Interview> list = interviews.findByOwnerIdAndStartsAtAfterOrderByStartsAtAsc(user.getId(),
                Instant.now().minus(Duration.ofDays(60)));
        Map<Long, JobApplication> apps = new HashMap<>();
        applications.findAllById(list.stream().map(Interview::getApplicationId).distinct().toList())
                .forEach(a -> apps.put(a.getId(), a));
        String ics = IcsWriter.calendar("Job interviews",
                list.stream().map(i -> InterviewService.toEvent(i, apps.get(i.getApplicationId()))).toList());
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofMinutes(15)).cachePrivate())
                .contentType(MediaType.parseMediaType("text/calendar; charset=UTF-8")).body(ics);
    }

    @GetMapping("/api/calendar/feed")
    @Operation(summary = "Your private calendar feed URL")
    @Transactional(readOnly = true)
    public Map<String, String> feedUrl(@AuthenticationPrincipal Jwt jwt) {
        return Map.of("url", url(authService.get(AuthUtils.userId(jwt)).getCalendarToken()));
    }

    @PostMapping("/api/calendar/feed/rotate")
    @Operation(summary = "Issue a new feed URL; the old one stops working")
    public Map<String, String> rotate(@AuthenticationPrincipal Jwt jwt) {
        return Map.of("url", url(authService.rotateCalendarToken(AuthUtils.userId(jwt))));
    }

    private String url(String token) {
        return publicApiUrl + "/api/public/calendar/" + token + ".ics";
    }
}
