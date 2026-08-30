package com.ielts.classroom.infrastructure;

import com.ielts.contracts.ClassroomMembership;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The answer to "may this teacher see this student", for the modules that have
 * to ask it.
 *
 * <p>Kept apart from {@link ClassroomService} on purpose. This is consumed by
 * Report and by Scoring's marking queue on every request they authorise, so it
 * is three queries and nothing else — no names resolved, no papers labelled,
 * nothing that would make an authorisation check expensive enough to be tempted
 * to cache.
 */
@Service
public class ClassroomMembershipService implements ClassroomMembership {

    private final ClassMemberRepository members;

    public ClassroomMembershipService(ClassMemberRepository members) {
        this.members = members;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean teaches(UUID teacherId, UUID candidateId) {
        // A walk-in attempt belongs to no candidate, and no teacher teaches
        // nobody: without this the null would widen into "anyone may see it".
        if (teacherId == null || candidateId == null) {
            return false;
        }
        return members.isTaughtBy(teacherId, candidateId);
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> studentsOf(UUID teacherId) {
        return teacherId == null ? Set.of() : members.studentIdsOfTeacher(teacherId);
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> visibleStudents(UUID teacherId, Collection<UUID> candidateIds) {
        if (teacherId == null || candidateIds == null || candidateIds.isEmpty()) {
            return Set.of();
        }
        return members.visibleStudentIds(teacherId, candidateIds);
    }
}
