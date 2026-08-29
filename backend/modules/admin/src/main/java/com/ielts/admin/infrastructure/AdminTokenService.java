package com.ielts.admin.infrastructure;

import com.ielts.admin.domain.AdminUser;
import com.ielts.security.BearerTokenService;
import org.springframework.stereotype.Service;

@Service
public class AdminTokenService extends BearerTokenService {

    public AdminTokenService(AdminJwtProperties properties) {
        super(properties);
    }

    public IssuedToken issueToken(AdminUser user) {
        return issue(
                user.getId().toString(),
                user.getEmail(),
                user.getRole().displayName(),
                user.getTokenVersion());
    }
}
