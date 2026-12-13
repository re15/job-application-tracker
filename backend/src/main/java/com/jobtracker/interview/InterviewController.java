package com.jobtracker.interview;

import com.jobtracker.auth.AuthUtils;
import com.jobtracker.interview.InterviewDtos.InterviewRequest;
import com.jobtracker.interview.InterviewDtos.InterviewResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Validated
@Tag(name = "Interviews")
public class InterviewController {

    private final InterviewService service;

    public InterviewController(InterviewService service) {
        this.service = service;
    }

    @PostMapping("/applications/{applicationId}/interviews")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Schedule an interview (moves the application to Interview, adds a thank-you reminder)")
    public InterviewResponse create(@AuthenticationPrincipal Jwt jwt, @PathVariable Long applicationId,
            @Valid @RequestBody InterviewRequest request) {
        return service.create(AuthUtils.userId(jwt), applicationId, request);
    }

    @GetMapping("/interviews/upcoming")
    @Operation(summary = "Interviews in the next N days")
    public List<InterviewResponse> upcoming(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "14") @Min(1) @Max(90) int days) {
        return service.upcoming(AuthUtils.userId(jwt), days);
    }

    @PutMapping("/interviews/{id}")
    public InterviewResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
            @Valid @RequestBody InterviewRequest request) {
        return service.update(AuthUtils.userId(jwt), id, request);
    }

    @DeleteMapping("/interviews/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        service.delete(AuthUtils.userId(jwt), id);
    }

    @GetMapping(value = "/interviews/{id}/ics", produces = "text/calendar")
    @Operation(summary = "Download one interview as an .ics file (add to any calendar)")
    public ResponseEntity<String> ics(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"interview-" + id + ".ics\"")
                .contentType(MediaType.parseMediaType("text/calendar; charset=UTF-8"))
                .body(service.ics(AuthUtils.userId(jwt), id));
    }
}
