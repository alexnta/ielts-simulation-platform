package com.ielts.contracts;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Minimal staff labels for authorized class rosters; no credentials or global permissions. */
public interface StaffDirectory {
    Map<UUID, String> emailsById(Collection<UUID> staffIds);
}
