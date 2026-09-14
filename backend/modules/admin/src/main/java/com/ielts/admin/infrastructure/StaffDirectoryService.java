package com.ielts.admin.infrastructure;

import com.ielts.contracts.StaffDirectory;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StaffDirectoryService implements StaffDirectory {
    private final AdminUserRepository users;

    public StaffDirectoryService(AdminUserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, String> emailsById(Collection<UUID> staffIds) {
        if (staffIds == null || staffIds.isEmpty()) return Map.of();
        Map<UUID, String> result = new HashMap<>();
        users.findAllById(staffIds).forEach(user -> result.put(user.getId(), user.getEmail()));
        return result;
    }
}
