package com.ielts.admin.infrastructure;

import com.ielts.security.PasswordHasher;
import com.ielts.admin.domain.AdminUser;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminAuthService {

    public record LoginResult(boolean success, String token, OffsetDateTime expiresAtUtc, String error) {

        static LoginResult invalidCredentials() {
            return new LoginResult(false, null, null, "Invalid email or password.");
        }
    }

    private final AdminUserRepository users;
    private final AdminTokenService tokenService;

    public AdminAuthService(AdminUserRepository users, AdminTokenService tokenService) {
        this.users = users;
        this.tokenService = tokenService;
    }

    @Transactional
    public LoginResult login(String email, String password) {
        Optional<AdminUser> found = users.findByEmail(AdminUser.normalizeEmail(email));
        // One branch for "no such user", "deactivated" and "wrong password", so the
        // response never tells a caller which of the three it was.
        if (found.isEmpty() || !found.get().isActive()
                || !PasswordHasher.verify(found.get().getPasswordHash(), password)) {
            return LoginResult.invalidCredentials();
        }

        AdminUser user = found.get();
        // Staff hashes are the oldest in the database - some were written by the
        // .NET host - so this is where they stop being 100,000-iteration hashes.
        if (PasswordHasher.needsRehash(user.getPasswordHash())) {
            user.upgradePasswordHash(PasswordHasher.hash(password));
        }
        user.recordLogin(OffsetDateTime.now(ZoneOffset.UTC));
        users.save(user);

        AdminTokenService.IssuedToken issued = tokenService.issueToken(user);
        return new LoginResult(true, issued.token(), issued.expiresAtUtc(), null);
    }

    @Transactional
    public LoginResult changeOwnPassword(UUID userId, String currentPassword, String newPassword) {
        Optional<AdminUser> found = users.findById(userId);
        if (found.isEmpty() || !found.get().isActive()
                || !PasswordHasher.verify(found.get().getPasswordHash(), currentPassword)) {
            return LoginResult.invalidCredentials();
        }

        AdminUser user = found.get();
        user.changePassword(PasswordHasher.hash(newPassword));
        users.save(user);
        return new LoginResult(true, null, null, null);
    }
}
