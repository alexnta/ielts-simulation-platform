package com.ielts.admin;

import com.ielts.admin.domain.AdminRole;
import com.ielts.admin.infrastructure.AdminAuthService;
import com.ielts.admin.infrastructure.AdminUserManagementService;
import com.ielts.admin.infrastructure.AdminUserManagementService.AdminUserResult;
import com.ielts.admin.infrastructure.AdminUserManagementService.AdminUserSummary;
import java.net.URI;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The admin console API. Response bodies and status codes mirror the .NET host
 * one-for-one, including the {@code {"error": "..."}} shape the SPA reads.
 */
@RestController
public class AdminController {

    public record LoginRequest(String email, String password) {
    }

    public record ChangeOwnPasswordRequest(String currentPassword, String newPassword) {
    }

    public record CreateUserRequest(String email, String password, String role) {
    }

    public record ResetPasswordRequest(String newPassword) {
    }

    public record SetStatusRequest(boolean isActive) {
    }

    public record ErrorResponse(String error) {
    }

    public record LoginResponse(String token, OffsetDateTime expiresAtUtc) {
    }

    public record OutcomeResponse(String outcome) {
    }

    public record UsersResponse(List<AdminUserSummary> users) {
    }

    public record UserResponse(AdminUserSummary user) {
    }

    public record OutcomeUserResponse(String outcome, AdminUserSummary user) {
    }

    private final AdminAuthService authService;
    private final AdminUserManagementService users;

    public AdminController(AdminAuthService authService, AdminUserManagementService users) {
        this.authService = authService;
        this.users = users;
    }

    @PostMapping("/api/admin/auth/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request) {
        if (isBlank(request.email()) || isBlank(request.password())) {
            return ResponseEntity.badRequest().body(new ErrorResponse("Email and password are required."));
        }

        AdminAuthService.LoginResult result = authService.login(request.email(), request.password());
        return result.success()
                ? ResponseEntity.ok(new LoginResponse(result.token(), result.expiresAtUtc()))
                : ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse(result.error()));
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Editor')")
    @PutMapping("/api/admin/auth/password")
    public ResponseEntity<?> changeOwnPassword(
            @RequestBody ChangeOwnPasswordRequest request,
            Authentication authentication) {
        Optional<UUID> actor = currentUserId(authentication);
        if (actor.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String passwordError = validatePassword(request.newPassword());
        if (passwordError != null) {
            return ResponseEntity.badRequest().body(new ErrorResponse(passwordError));
        }

        AdminAuthService.LoginResult result =
                authService.changeOwnPassword(actor.get(), request.currentPassword(), request.newPassword());
        return result.success()
                ? ResponseEntity.ok(new OutcomeResponse("Updated"))
                : ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse(result.error()));
    }

    @PreAuthorize("hasAuthority('Admin')")
    @GetMapping("/api/admin/users")
    public ResponseEntity<?> listUsers() {
        return ResponseEntity.ok(new UsersResponse(users.getAll()));
    }

    @PreAuthorize("hasAuthority('Admin')")
    @PostMapping("/api/admin/users")
    public ResponseEntity<?> createUser(@RequestBody CreateUserRequest request) {
        String emailError = validateEmail(request.email());
        if (emailError != null) {
            return ResponseEntity.badRequest().body(new ErrorResponse(emailError));
        }

        String passwordError = validatePassword(request.password());
        if (passwordError != null) {
            return ResponseEntity.badRequest().body(new ErrorResponse(passwordError));
        }

        Optional<AdminRole> role = AdminRole.tryParse(request.role());
        if (role.isEmpty()) {
            return ResponseEntity.badRequest().body(new ErrorResponse("Role must be 'Admin' or 'Editor'."));
        }

        AdminUserResult result = users.create(request.email(), request.password(), role.get());
        return switch (result.outcome()) {
            case "Created" -> ResponseEntity
                    .created(URI.create("/api/admin/users/" + result.user().id()))
                    .body(new UserResponse(result.user()));
            case "Duplicate" -> ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(result.error()));
            default -> ResponseEntity.badRequest().body(new ErrorResponse(result.error()));
        };
    }

    @PreAuthorize("hasAuthority('Admin')")
    @PutMapping("/api/admin/users/{userId}/password")
    public ResponseEntity<?> resetPassword(
            @PathVariable UUID userId,
            @RequestBody ResetPasswordRequest request) {
        String passwordError = validatePassword(request.newPassword());
        if (passwordError != null) {
            return ResponseEntity.badRequest().body(new ErrorResponse(passwordError));
        }

        return toUserResponse(users.setPassword(userId, request.newPassword()));
    }

    @PreAuthorize("hasAuthority('Admin')")
    @PutMapping("/api/admin/users/{userId}/status")
    public ResponseEntity<?> setStatus(
            @PathVariable UUID userId,
            @RequestBody SetStatusRequest request,
            Authentication authentication) {
        Optional<UUID> actor = currentUserId(authentication);
        if (actor.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        return toUserResponse(users.setStatus(userId, request.isActive(), actor.get()));
    }

    private static ResponseEntity<?> toUserResponse(AdminUserResult result) {
        return switch (result.outcome()) {
            case "Updated" -> ResponseEntity.ok(new OutcomeUserResponse(result.outcome(), result.user()));
            case "NotFound" -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(result.error()));
            default -> ResponseEntity.badRequest().body(new ErrorResponse(result.error()));
        };
    }

    private static Optional<UUID> currentUserId(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(authentication.getName()));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String validateEmail(String email) {
        if (isBlank(email)) {
            return "Email is required.";
        }

        String trimmed = email.trim();
        if (trimmed.length() > 256) {
            return "Email must not exceed 256 characters.";
        }

        if (!trimmed.contains("@") || trimmed.startsWith("@") || trimmed.endsWith("@")) {
            return "Email is not a valid address.";
        }

        return null;
    }

    private static String validatePassword(String password) {
        if (isBlank(password)) {
            return "Password is required.";
        }

        if (password.length() < 10 || password.length() > 128) {
            return "Password must be between 10 and 128 characters.";
        }

        return null;
    }
}
