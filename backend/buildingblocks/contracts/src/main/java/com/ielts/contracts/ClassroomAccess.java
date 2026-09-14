package com.ielts.contracts;

import java.util.Set;
import java.util.UUID;

/** Classroom-owned live authorization; no catalog or identity persistence in its implementation. */
public interface ClassroomAccess {
    /** Owner, Teacher, Student or null. Admin may manage existing classes. */
    String role(UUID classId, ClassActor actor);
    /** Active members may read class-published content; archived/unknown classes fail closed. */
    boolean canView(UUID classId, ClassActor actor);
    /** Active Owner/Teacher/Admin may author and assign. */
    boolean canTeach(UUID classId, ClassActor actor);
    /** Current Owner/Teacher/Admin may review historical class results, including archived classes. */
    boolean canReview(UUID classId, ClassActor actor);
    boolean canManage(UUID classId, ClassActor actor);
    /** Candidate students only, never teacher collaborators. Empty is not global visibility. */
    Set<UUID> studentsOf(ClassActor actor);
    /** Per-class student AND assigned-version intersection; never a cross-class Cartesian product. */
    Set<UUID> reviewableAttempts(ClassActor actor);
    Set<UUID> reviewableAttempts(UUID classId, ClassActor actor);
}
