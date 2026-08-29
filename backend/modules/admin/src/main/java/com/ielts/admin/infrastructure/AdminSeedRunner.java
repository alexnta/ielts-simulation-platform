package com.ielts.admin.infrastructure;

import com.ielts.admin.domain.AdminPasswordHasher;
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

        users.save(new AdminUser(UUID.randomUUID(), normalizedEmail, AdminPasswordHasher.hash(password)));
    }
}
