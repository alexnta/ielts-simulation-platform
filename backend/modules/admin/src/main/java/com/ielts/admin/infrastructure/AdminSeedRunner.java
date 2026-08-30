package com.ielts.admin.infrastructure;

import com.ielts.security.PasswordHasher;
import com.ielts.admin.domain.AdminUser;
import java.util.UUID;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Creates the configured seed administrator on first start. Does nothing when no
 * seed credentials are configured, and never overwrites an existing account.
 */
@Component
public class AdminSeedRunner implements ApplicationRunner {

    private final AdminUserRepository users;
    private final AdminSeedProperties properties;

    public AdminSeedRunner(AdminUserRepository users, AdminSeedProperties properties) {
        this.users = users;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        String email = properties.getEmail();
        String password = properties.getPassword();
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            return;
        }

        String normalizedEmail = AdminUser.normalizeEmail(email);
        if (users.existsByEmail(normalizedEmail)) {
            return;
        }

        // The raw address, not the normalised one: the constructor derives the
        // matching key itself and keeps what was configured for display.
        users.save(new AdminUser(UUID.randomUUID(), email, PasswordHasher.hash(password)));
    }
}
