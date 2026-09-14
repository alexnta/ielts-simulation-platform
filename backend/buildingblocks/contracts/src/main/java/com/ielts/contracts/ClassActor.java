package com.ielts.contracts;

import java.util.UUID;

/** Authenticated identity namespace; never inferred from browser-supplied role fields. */
public record ClassActor(String kind, UUID id, boolean administrator) {
    public ClassActor {
        if (!("Candidate".equals(kind) || "Staff".equals(kind)) || id == null
                || (administrator && !"Staff".equals(kind))) {
            throw new IllegalArgumentException("Invalid class actor.");
        }
    }

    public static ClassActor fromPrincipal(Object principal) {
        if (principal instanceof CandidatePrincipal candidate) {
            return new ClassActor("Candidate", candidate.candidateId(), false);
        }
        if (principal instanceof AdminPrincipal staff) {
            return new ClassActor("Staff", staff.userId(), AdminPolicies.ADMIN.equals(staff.role()));
        }
        return null;
    }
}
