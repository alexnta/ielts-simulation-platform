package com.ielts.classroom.infrastructure;

import com.ielts.classroom.domain.ClassMember;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClassMemberRepository extends JpaRepository<ClassMember, ClassMember.Key> {

    List<ClassMember> findByKeyClassIdOrderByJoinedAt(UUID classId);

    List<ClassMember> findByKeyCandidateId(UUID candidateId);

    boolean existsByKeyClassIdAndKeyCandidateId(UUID classId, UUID candidateId);

    long countByKeyClassId(UUID classId);

    /**
     * Every student of every class this teacher owns. The join is inside this
     * module's own schema, which is why it can be one query rather than a
     * contract call to somebody else's table.
     */
    @Query("""
            select m.key.candidateId from ClassMember m, Classroom c
            where m.key.classId = c.id and c.teacherId = :teacherId
            """)
    Set<UUID> studentIdsOfTeacher(@Param("teacherId") UUID teacherId);

    @Query("""
            select m.key.candidateId from ClassMember m, Classroom c
            where m.key.classId = c.id and c.teacherId = :teacherId
              and m.key.candidateId in :candidateIds
            """)
    Set<UUID> visibleStudentIds(
            @Param("teacherId") UUID teacherId, @Param("candidateIds") Collection<UUID> candidateIds);

    @Query("""
            select count(m) > 0 from ClassMember m, Classroom c
            where m.key.classId = c.id and c.teacherId = :teacherId
              and m.key.candidateId = :candidateId
            """)
    boolean isTaughtBy(@Param("teacherId") UUID teacherId, @Param("candidateId") UUID candidateId);
}
