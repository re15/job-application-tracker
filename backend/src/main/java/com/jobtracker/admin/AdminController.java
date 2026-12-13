package com.jobtracker.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Role-based access example: only users listed in ADMIN_EMAILS (JWT scope ADMIN) can call this.
 * Returns aggregate numbers only, never other users' data.
 */
@RestController
@RequestMapping("/api/admin")
@Tag(name = "Admin")
@PreAuthorize("hasAuthority('SCOPE_ADMIN')")
public class AdminController {

    private final NamedParameterJdbcTemplate jdbc;

    public AdminController(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/overview")
    @Operation(summary = "Instance-wide usage numbers (ADMIN only)")
    public Map<String, Object> overview() {
        return jdbc.queryForMap("""
                SELECT (SELECT count(*) FROM users) AS users,
                       (SELECT count(*) FROM users WHERE created_at > now() - interval '7 days') AS new_users_7d,
                       (SELECT count(*) FROM applications) AS applications,
                       (SELECT count(*) FROM interviews) AS interviews,
                       (SELECT count(*) FROM google_connections) AS google_connections,
                       (SELECT count(*) FROM reminders WHERE NOT done AND due_at < now()) AS overdue_reminders
                """, Map.of());
    }
}
