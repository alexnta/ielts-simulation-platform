package com.ielts.contracts;

import java.util.UUID;

/**
 * Who is making an admin request. Both fields are needed and neither substitutes
 * for the other: authorisation decisions key on the id, while a record of who
 * marked an essay has to be readable by a person.
 */
public record AdminPrincipal(UUID userId, String email, String role) {

    @Override
    public String toString() {
        return userId.toString();
    }
}
