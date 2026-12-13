package com.jobtracker.auth;

import com.jobtracker.common.ConflictException;
import com.jobtracker.common.NotFoundException;
import com.jobtracker.config.AppProperties;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final List<String> adminEmails;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, TokenService tokenService,
            AppProperties properties) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.adminEmails = properties.adminEmails() == null ? List.of()
                : properties.adminEmails().stream().map(e -> e.trim().toLowerCase(Locale.ROOT)).filter(e -> !e.isEmpty())
                        .toList();
    }

    @Transactional
    public AuthDtos.AuthResponse register(AuthDtos.RegisterRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("An account with this email already exists");
        }
        User user = new User(email, passwordEncoder.encode(request.password()), request.displayName().trim(),
                randomToken());
        user.setRole(adminEmails.contains(email) ? Role.ADMIN : Role.USER);
        users.save(user);
        log.info("Registered user id={} role={}", user.getId(), user.getRole());
        return tokenService.issue(user);
    }

    @Transactional
    public AuthDtos.AuthResponse login(AuthDtos.LoginRequest request) {
        User user = users.findByEmailIgnoreCase(request.email().trim())
                .filter(u -> passwordEncoder.matches(request.password(), u.getPasswordHash()))
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));
        // ADMIN_EMAILS can change between deployments; keep the stored role in step.
        Role expected = adminEmails.contains(user.getEmail()) ? Role.ADMIN : Role.USER;
        if (user.getRole() != expected) {
            user.setRole(expected);
        }
        return tokenService.issue(user);
    }

    @Transactional(readOnly = true)
    public AuthDtos.UserResponse me(Long userId) {
        return AuthDtos.UserResponse.from(get(userId));
    }

    @Transactional
    public AuthDtos.UserResponse updateSettings(Long userId, AuthDtos.SettingsRequest request) {
        User user = get(userId);
        if (request.displayName() != null && !request.displayName().isBlank()) {
            user.setDisplayName(request.displayName().trim());
        }
        if (request.followUpDays() != null) {
            user.setFollowUpDays(request.followUpDays());
        }
        if (request.emailReminders() != null) {
            user.setEmailReminders(request.emailReminders());
        }
        return AuthDtos.UserResponse.from(user);
    }

    /** Invalidates the old calendar feed URL. */
    @Transactional
    public String rotateCalendarToken(Long userId) {
        User user = get(userId);
        user.setCalendarToken(randomToken());
        return user.getCalendarToken();
    }

    public User get(Long userId) {
        return users.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
    }

    static String randomToken() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
