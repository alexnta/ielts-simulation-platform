package com.ielts.classroom.infrastructure;

import com.ielts.classroom.domain.ClassMember;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClassMemberRepository extends JpaRepository<ClassMember, ClassMember.Key> {

    List<ClassMember> findByKeyClassIdOrderByJoinedAt(UUID classId);

    List<ClassMember> findByKeyActorKindAndKeyActorId(String actorKind, UUID actorId);

    List<ClassMember> findByKeyClassIdAndRoleOrderByJoinedAt(UUID classId, String role);

    Optional<ClassMember> findByKeyClassIdAndKeyActorKindAndKeyActorId(UUID classId, String actorKind, UUID actorId);

    boolean existsByKeyClassIdAndKeyActorKindAndKeyActorId(UUID classId, String actorKind, UUID actorId);

    long countByKeyClassIdAndRole(UUID classId, String role);

    @Query("""
            select m.key.actorId from ClassMember m
            where m.key.actorKind = 'Candidate' and m.role = 'Student'
              and m.key.classId in (
                select t.key.classId from ClassMember t
                where t.key.actorKind = :actorKind and t.key.actorId = :actorId
                  and t.role in ('Owner', 'Teacher')
              )
            """)
    Set<UUID> studentIdsOfTeacherActor(@Param("actorKind") String actorKind, @Param("actorId") UUID actorId);

    @Query("""
            select m.key.actorId from ClassMember m
            where m.key.actorKind = 'Candidate' and m.role = 'Student'
              and m.key.actorId in :candidateIds
              and m.key.classId in (
                select t.key.classId from ClassMember t
                where t.key.actorKind = :actorKind and t.key.actorId = :actorId
                  and t.role in ('Owner', 'Teacher')
              )
            """)
    Set<UUID> visibleStudentIdsForTeacherActor(
            @Param("actorKind") String actorKind,
            @Param("actorId") UUID actorId,
            @Param("candidateIds") Collection<UUID> candidateIds);

    @Query("""
            select count(m) > 0 from ClassMember m
            where m.key.actorKind = 'Candidate' and m.role = 'Student'
              and m.key.actorId = :candidateId
              and m.key.classId in (
                select t.key.classId from ClassMember t
                where t.key.actorKind = :actorKind and t.key.actorId = :actorId
                  and t.role in ('Owner', 'Teacher')
              )
            """)
    boolean isTaughtByActor(
            @Param("actorKind") String actorKind, @Param("actorId") UUID actorId, @Param("candidateId") UUID candidateId);

    @Query("""
            select t.key.classId from ClassMember t
            where t.key.actorKind = :actorKind and t.key.actorId = :actorId
              and t.role in ('Owner', 'Teacher')
            """)
    Set<UUID> teachingClassIds(@Param("actorKind") String actorKind, @Param("actorId") UUID actorId);

    @Query("""
            select m.key.actorId from ClassMember m
            where m.key.classId = :classId and m.key.actorKind = 'Candidate' and m.role = 'Student'
            """)
    Set<UUID> studentIdsInClass(@Param("classId") UUID classId);

    // Legacy staff Teacher contract methods.
    default Set<UUID> studentIdsOfTeacher(UUID teacherId) {
        return teacherId == null ? Set.of() : studentIdsOfTeacherActor(ClassMember.STAFF, teacherId);
    }

    default Set<UUID> visibleStudentIds(UUID teacherId, Collection<UUID> candidateIds) {
        return teacherId == null || candidateIds == null || candidateIds.isEmpty()
                ? Set.of()
                : visibleStudentIdsForTeacherActor(ClassMember.STAFF, teacherId, candidateIds);
    }

    default boolean isTaughtBy(UUID teacherId, UUID candidateId) {
        return teacherId != null && candidateId != null && isTaughtByActor(ClassMember.STAFF, teacherId, candidateId);
    }
}
