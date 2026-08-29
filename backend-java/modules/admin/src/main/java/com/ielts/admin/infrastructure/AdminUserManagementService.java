package com.ielts.admin.infrastructure;

import com.ielts.admin.domain.AdminPasswordHasher;
import com.ielts.admin.domain.AdminRole;
import com.ielts.admin.domain.AdminUser;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminUserManagementService {

    public record AdminUserSummary(
            UUID id,
            String email,
            String role,
            boolean isActive,
            OffsetDateTime createdAt,
            OffsetDateTime lastLoginAt) {
    }

    /** Outcome is the switch the endpoint maps to a status code, as in the .NET host. */
    public record AdminUserResult(String outcome, String error, AdminUserSummary user) {

        static AdminUserResult of(String outcome, String error) {
            return new AdminUserResult(outcome, error, null);
        }
    }

    private final AdminUserRepository users;

    public AdminUserManagementService(AdminUserRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<AdminUserSummary> getAll() {
        return users.findAllByOrderByEmailAsc().stream().map(AdminUserManagementService::toSummary).toList();
    }

    @Transactional
    public AdminUserResult create(String email, String password, AdminRole role) {
        String normalizedEmail = AdminUser.normalizeEmail(email);
        if (users.existsByEmail(normalizedEmail)) {
            return AdminUserResult.of("Duplicate",
                    "An account with email '" + email.trim() + "' already exists.");
        }

        AdminUser user = new AdminUser(UUID.randomUUID(), normalizedEmail, AdminPasswordHasher.hash(password), role);
        users.save(user);
        return new AdminUserResult("Created", null, toSummary(user));
    }

    @Transactional
    public AdminUserResult setPassword(UUID userId, String newPassword) {
        Optional<AdminUser> found = users.findById(userId);
        if (found.isEmpty()) {
            return AdminUserResult.of("NotFound", "Admin user not found.");
        }

        AdminUser user = found.get();
        user.changePassword(AdminPasswordHasher.hash(newPassword));
        users.save(user);
        return new AdminUserResult("Updated", null, toSummary(user));
    }

    @Transactional
    public AdminUserResult setStatus(UUID userId, boolean isActive, UUID actorUserId) {
        if (!isActive && userId.equals(actorUserId)) {
            return AdminUserResult.of("Rejected", "You cannot deactivate your own account.");
        }

        Optional<AdminUser> found = users.findById(userId);
        if (found.isEmpty()) {
            return AdminUserResult.of("NotFound", "Admin user not found.");
        }

        AdminUser user = found.get();
        // Never let the last active administrator be switched off: nobody could
        // then manage users or publish an exam.
        if (!isActive && user.getRole() == AdminRole.ADMIN
                && users.countByRoleAndActiveTrue(AdminRole.ADMIN) <= 1) {
            return AdminUserResult.of("Rejected", "At least one active administrator is required.");
        }

        if (isActive == user.isActive()) {
            return AdminUserResult.of("Duplicate",
                    "The account is already " + (isActive ? "active" : "inactive") + ".");
        }

        if (isActive) {
            user.activate();
        } else {
            user.deactivate();
        }

        users.save(user);
        return new AdminUserResult("Updated", null, toSummary(user));
    }

    private static AdminUserSummary toSummary(AdminUser user) {
        return new AdminUserSummary(
                user.getId(),
                user.getEmail(),
                user.getRole().displayName(),
                user.isActive(),
                user.getCreatedAt(),
                user.getLastLoginAt());
    }
}
