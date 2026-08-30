package com.ielts.classroom.infrastructure;

import com.ielts.classroom.domain.ClassAssignment;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClassAssignmentRepository extends JpaRepository<ClassAssignment, ClassAssignment.Key> {

    List<ClassAssignment> findByKeyClassIdOrderByAssignedAtDesc(UUID classId);

    List<ClassAssignment> findByKeyClassIdIn(Collection<UUID> classIds);

    long countByKeyClassId(UUID classId);
}
