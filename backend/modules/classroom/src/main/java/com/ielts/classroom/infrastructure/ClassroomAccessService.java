package com.ielts.classroom.infrastructure;

import com.ielts.classroom.domain.ClassAssignment;
import com.ielts.classroom.domain.ClassMember;
import com.ielts.contracts.CandidateAttemptDirectory;
import com.ielts.contracts.ClassActor;
import com.ielts.contracts.ClassroomAccess;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Classroom-owned live authorization. Does not consume CatalogAccess, avoiding bean cycles. */
@Service
public class ClassroomAccessService implements ClassroomAccess {

    private final ClassroomService classrooms;
    private final ClassMemberRepository members;
    private final ClassAssignmentRepository assignments;
    private final CandidateAttemptDirectory attempts;

    public ClassroomAccessService(ClassroomService classrooms, ClassMemberRepository members,
            ClassAssignmentRepository assignments, CandidateAttemptDirectory attempts) {
        this.classrooms = classrooms;
        this.members = members;
        this.assignments = assignments;
        this.attempts = attempts;
    }

    @Override
    @Transactional(readOnly = true)
    public String role(UUID classId, ClassActor actor) {
        return classrooms.roleOf(classId, actor).orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean canView(UUID classId, ClassActor actor) {
        return classrooms.canView(classId, actor);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean canTeach(UUID classId, ClassActor actor) {
        return classrooms.canTeach(classId, actor);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean canReview(UUID classId, ClassActor actor) {
        return classrooms.canReview(classId, actor);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean canManage(UUID classId, ClassActor actor) {
        return classrooms.canManage(classId, actor);
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> studentsOf(ClassActor actor) {
        if (actor == null) {
            return Set.of();
        }
        return members.studentIdsOfTeacherActor(actor.kind(), actor.id());
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> reviewableAttempts(ClassActor actor) {
        if (actor == null) {
            return Set.of();
        }
        return members.teachingClassIds(actor.kind(), actor.id()).stream()
                .flatMap(classId -> reviewableAttempts(classId, actor).stream())
                .collect(Collectors.toSet());
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> reviewableAttempts(UUID classId, ClassActor actor) {
        if (actor == null || !classrooms.canReview(classId, actor)) {
            return Set.of();
        }
        Set<UUID> studentIds = members.studentIdsInClass(classId);
        List<UUID> versionIds = assignments.findByKeyClassIdOrderByAssignedAtDesc(classId).stream()
                .map(ClassAssignment::getExamVersionId)
                .toList();
        if (studentIds.isEmpty() || versionIds.isEmpty()) {
            return Set.of();
        }
        return attempts.attemptsOf(studentIds, versionIds).stream()
                .map(CandidateAttemptDirectory.SatAttempt::attemptId)
                .collect(Collectors.toSet());
    }
}
