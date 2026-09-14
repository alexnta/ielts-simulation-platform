package com.ielts.classroom.infrastructure;

import com.ielts.classroom.domain.ClassMember;
import com.ielts.contracts.ClassroomMembership;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Legacy staff-teacher membership contract, now backed by typed class_members authority. */
@Service
public class ClassroomMembershipService implements ClassroomMembership {

    private final ClassMemberRepository members;

    public ClassroomMembershipService(ClassMemberRepository members) {
        this.members = members;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean teaches(UUID teacherId, UUID candidateId) {
        if (teacherId == null || candidateId == null) return false;
        return members.isTaughtByActor(ClassMember.STAFF, teacherId, candidateId);
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> studentsOf(UUID teacherId) {
        return teacherId == null ? Set.of() : members.studentIdsOfTeacherActor(ClassMember.STAFF, teacherId);
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> visibleStudents(UUID teacherId, Collection<UUID> candidateIds) {
        if (teacherId == null || candidateIds == null || candidateIds.isEmpty()) return Set.of();
        return members.visibleStudentIdsForTeacherActor(ClassMember.STAFF, teacherId, candidateIds);
    }
}
