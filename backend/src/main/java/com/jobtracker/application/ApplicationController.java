package com.jobtracker.application;

import com.jobtracker.application.ApplicationDtos.ApplicationDetail;
import com.jobtracker.application.ApplicationDtos.ApplicationRequest;
import com.jobtracker.application.ApplicationDtos.ApplicationResponse;
import com.jobtracker.application.ApplicationDtos.Board;
import com.jobtracker.application.ApplicationDtos.StatusRequest;
import com.jobtracker.auth.AuthUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Sort;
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
@RequestMapping("/api/applications")
@Tag(name = "Applications")
public class ApplicationController {

    private static final Set<String> SORTABLE = Set.of("company", "roleTitle", "appliedOn", "statusChangedAt",
            "priority", "createdAt", "status");

    private final ApplicationService service;

    public ApplicationController(ApplicationService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Search and filter applications")
    public List<ApplicationResponse> list(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ApplicationStatus status,
            @RequestParam(required = false) Source source,
            @RequestParam(required = false) WorkMode workMode,
            @RequestParam(required = false) Integer minPriority,
            @RequestParam(required = false) Boolean staleOnly,
            @RequestParam(defaultValue = "statusChangedAt") String sort,
            @RequestParam(defaultValue = "desc") String direction) {
        String field = SORTABLE.contains(sort) ? sort : "statusChangedAt";
        Sort order = Sort.by("asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC, field)
                .and(Sort.by("id"));
        return service.list(AuthUtils.userId(jwt), new ApplicationService.Filter(q, status, source, workMode,
                minPriority, staleOnly), order);
    }

    @GetMapping("/board")
    @Operation(summary = "All applications grouped into board columns, in board order")
    public Board board(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String q,
            @RequestParam(required = false) Source source, @RequestParam(required = false) WorkMode workMode,
            @RequestParam(required = false) Integer minPriority) {
        return service.board(AuthUtils.userId(jwt), new ApplicationService.Filter(q, null, source, workMode,
                minPriority, null));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApplicationResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ApplicationRequest request) {
        return service.create(AuthUtils.userId(jwt), request);
    }

    @GetMapping("/{id}")
    @Operation(summary = "An application with its status history, interviews and reminders")
    public ApplicationDetail get(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return service.detail(AuthUtils.userId(jwt), id);
    }

    @PutMapping("/{id}")
    public ApplicationResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
            @Valid @RequestBody ApplicationRequest request) {
        return service.update(AuthUtils.userId(jwt), id, request);
    }

    @PostMapping("/{id}/status")
    @Operation(summary = "Move to a status and/or board position; records history and runs follow-up automation")
    public ApplicationResponse move(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
            @Valid @RequestBody StatusRequest request) {
        return service.move(AuthUtils.userId(jwt), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        service.delete(AuthUtils.userId(jwt), id);
    }
}
