package com.ielts.admin.infrastructure;

import com.ielts.admin.domain.AdminRole;
import com.ielts.admin.domain.AdminUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AdminUserRepository extends JpaRepository<AdminUser, UUID> {

    Optional<AdminUser> findByEmail(String email);

    boolean existsByEmail(String email);

    List<AdminUser> findAllByOrderByEmailAsc();

    long countByRoleAndActiveTrue(AdminRole role);

    boolean existsByIdAndActiveTrueAndTokenVersion(UUID id, int tokenVersion);
}
