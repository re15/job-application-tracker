package com.jobtracker.reminder;

import com.jobtracker.auth.AuthUtils;
import com.jobtracker.reminder.ReminderDtos.ReminderRequest;
import com.jobtracker.reminder.ReminderDtos.ReminderResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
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
@Tag(name = "Reminders")
public class ReminderController {

    private final ReminderService service;

    public ReminderController(ReminderService service) {
        this.service = service;
    }

    @GetMapping("/reminders")
    @Operation(summary = "Open reminders, overdue first")
    public List<ReminderResponse> open(@AuthenticationPrincipal Jwt jwt) {
        return service.open(AuthUtils.userId(jwt));
    }

    @PostMapping("/applications/{applicationId}/reminders")
    @ResponseStatus(HttpStatus.CREATED)
    public ReminderResponse create(@AuthenticationPrincipal Jwt jwt, @PathVariable Long applicationId,
            @Valid @RequestBody ReminderRequest request) {
        return service.create(AuthUtils.userId(jwt), applicationId, request);
    }

    @PutMapping("/reminders/{id}")
    public ReminderResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
            @Valid @RequestBody ReminderRequest request) {
        return service.update(AuthUtils.userId(jwt), id, request);
    }

    @PostMapping("/reminders/{id}/done")
    @Operation(summary = "Mark done (done=false to reopen)")
    public ReminderResponse done(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
            @RequestParam(defaultValue = "true") boolean done) {
        return service.setDone(AuthUtils.userId(jwt), id, done);
    }

    @DeleteMapping("/reminders/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        service.delete(AuthUtils.userId(jwt), id);
    }
}
