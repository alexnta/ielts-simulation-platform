package com.ielts.contracts;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Which students a teacher is responsible for.
 *
 * <p>Owned by Classroom, for the same reason {@link AttemptAccessPolicy} is
 * owned by Attempt: it is the only module that knows, and one rule that every
 * caller asks cannot drift the way two copies of it would.
 *
 * <p>This exists because a classroom turns authorisation from a property of the
 * caller into a relationship between two people. Before it, staff meant staff:
 * any Admin or Editor could read any attempt in the system. A teacher may read
 * a paper because the student who sat it is in one of their classes, and that
 * sentence is what these methods answer.
 */
public interface ClassroomMembership {

    /**
     * Whether this student is in any class this teacher owns.
     *
     * <p>Answering for one student at a time is right for a single report, where
     * the caller holds one attempt and needs a yes or a no.
     */
    boolean teaches(UUID teacherId, UUID candidateId);

    /**
     * Every student in every class this teacher owns.
     *
     * <p>The batch form, for a queue screen that has to narrow a page of papers
     * rather than ask about one. An empty set means the teacher has no students,
     * which is a real answer and not a reason to fall back to showing everything.
     */
    Set<UUID> studentsOf(UUID teacherId);

    /** Which of {@code candidateIds} this teacher may see, in one round trip. */
    Set<UUID> visibleStudents(UUID teacherId, Collection<UUID> candidateIds);
}
