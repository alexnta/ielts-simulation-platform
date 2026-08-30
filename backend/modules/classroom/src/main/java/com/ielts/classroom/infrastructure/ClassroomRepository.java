package com.ielts.classroom.infrastructure;

import com.ielts.classroom.domain.Classroom;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClassroomRepository extends JpaRepository<Classroom, UUID> {

    Optional<Classroom> findByJoinCode(String joinCode);

    List<Classroom> findByTeacherIdOrderByCreatedAtDesc(UUID teacherId);

    List<Classroom> findAllByOrderByCreatedAtDesc();
}
