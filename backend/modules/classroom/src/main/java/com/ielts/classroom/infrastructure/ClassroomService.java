package com.ielts.classroom.infrastructure;

import com.ielts.classroom.domain.ClassAssignment;
import com.ielts.classroom.domain.ClassMember;
import com.ielts.classroom.domain.Classroom;
import com.ielts.classroom.infrastructure.ClassroomViews.AssignedExam;
import com.ielts.classroom.infrastructure.ClassroomViews.ClassDetails;
import com.ielts.classroom.infrastructure.ClassroomViews.ClassResults;
import com.ielts.classroom.infrastructure.ClassroomViews.ClassSummary;
import com.ielts.classroom.infrastructure.ClassroomViews.ResultCell;
import com.ielts.classroom.infrastructure.ClassroomViews.RosterEntry;
import com.ielts.classroom.infrastructure.ClassroomViews.StudentClassView;
import com.ielts.contracts.AttemptBandDirectory;
import com.ielts.contracts.AttemptBandDirectory.AttemptBand;
import com.ielts.contracts.CandidateAttemptDirectory;
import com.ielts.contracts.CandidateAttemptDirectory.SatAttempt;
import com.ielts.contracts.CandidateDirectory;
import com.ielts.contracts.CandidateDirectory.CandidateSummary;
import com.ielts.contracts.CatalogExamDirectory;
import com.ielts.contracts.CatalogExamDirectory.ExamSummary;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Classes, membership and assignment.
 *
 * <p>Everything a screen needs beyond ids is asked of the module that owns it:
 * who a student is from Candidate, what a paper is called from Catalog, what was
 * sat from Attempt, what it came to from Report. Four batch contracts, the same
 * shape the Writing marking queue already uses, and no table here holds a copy
 * of anything they own.
 */
@Service
public class ClassroomService {

    /**
     * The code space is 32^6, so a collision needs the draw to land on one of a
     * handful of taken codes. Checking first avoids it; the unique index is what
     * actually guarantees it, so a lost race is a failed request and never two
     * classes behind one code.
     */
    private static final int JOIN_CODE_ATTEMPTS = 10;

    private final ClassroomRepository classes;
    private final ClassMemberRepository members;
    private final ClassAssignmentRepository assignments;
    private final CandidateDirectory candidates;
    private final CatalogExamDirectory exams;
    private final CandidateAttemptDirectory attempts;
    private final AttemptBandDirectory bands;

    public ClassroomService(
            ClassroomRepository classes,
            ClassMemberRepository members,
            ClassAssignmentRepository assignments,
            CandidateDirectory candidates,
            CatalogExamDirectory exams,
            CandidateAttemptDirectory attempts,
            AttemptBandDirectory bands) {
        this.classes = classes;
        this.members = members;
        this.assignments = assignments;
        this.candidates = candidates;
        this.exams = exams;
        this.attempts = attempts;
        this.bands = bands;
    }

    // ---------------------------------------------------------------- teacher

    @Transactional
    public ClassSummary create(UUID teacherId, String name) {
        String validName = Classroom.requireName(name);
        Classroom created = new Classroom(UUID.randomUUID(), validName, teacherId, drawJoinCode());
        classes.save(created);
        return summarize(created);
    }

    @Transactional(readOnly = true)
    public List<ClassSummary> forTeacher(UUID teacherId) {
        return classes.findByTeacherIdOrderByCreatedAtDesc(teacherId).stream().map(this::summarize).toList();
    }

    /** An administrator sees every class, because supporting one means finding it. */
    @Transactional(readOnly = true)
    public List<ClassSummary> all() {
        return classes.findAllByOrderByCreatedAtDesc().stream().map(this::summarize).toList();
    }

    /**
     * Who owns this class, for a caller deciding whether to answer at all. The
     * controller asks this rather than the service taking a role, so what a
     * given role may do stays declared next to the endpoint with everything
     * else's.
     */
    @Transactional(readOnly = true)
    public Optional<UUID> ownerOf(UUID classId) {
        return classes.findById(classId).map(Classroom::getTeacherId);
    }

    @Transactional(readOnly = true)
    public Optional<ClassDetails> details(UUID classId) {
        return classes.findById(classId).map(classroom -> new ClassDetails(
                summarize(classroom), roster(classId), assignedExams(classId)));
    }

    @Transactional
    public Optional<ClassSummary> rename(UUID classId, String name) {
        return classes.findById(classId).map(classroom -> {
            classroom.rename(name);
            classes.save(classroom);
            return summarize(classroom);
        });
    }

    /**
     * A new code for a class whose old one has escaped. Membership is untouched:
     * the code is the door, not the register.
     */
    @Transactional
    public Optional<ClassSummary> rotateJoinCode(UUID classId) {
        return classes.findById(classId).map(classroom -> {
            classroom.rotateJoinCode(drawJoinCode());
            classes.save(classroom);
            return summarize(classroom);
        });
    }

    @Transactional
    public Optional<ClassSummary> setArchived(UUID classId, boolean archived) {
        return classes.findById(classId).map(classroom -> {
            if (archived) {
                classroom.archive();
            } else {
                classroom.reopen();
            }
            classes.save(classroom);
            return summarize(classroom);
        });
    }

    @Transactional
    public boolean assign(UUID classId, UUID examId, UUID examVersionId, UUID assignedBy) {
        if (classes.findById(classId).isEmpty()) {
            return false;
        }
        // Assigning the same paper twice is assigning it once, and the primary
        // key already says so; saving over it keeps the endpoint idempotent
        // rather than turning a double click into an error.
        assignments.save(new ClassAssignment(classId, examId, examVersionId, assignedBy));
        return true;
    }

    @Transactional
    public void unassign(UUID classId, UUID examVersionId) {
        assignments.deleteById(new ClassAssignment.Key(classId, examVersionId));
    }

    @Transactional
    public void removeStudent(UUID classId, UUID candidateId) {
        members.deleteById(new ClassMember.Key(classId, candidateId));
    }

    /**
     * The register. One cell per student per assigned paper, including the empty
     * ones — who has not started is the question a teacher opens this for.
     */
    @Transactional(readOnly = true)
    public Optional<ClassResults> results(UUID classId) {
        Optional<Classroom> found = classes.findById(classId);
        if (found.isEmpty()) {
            return Optional.empty();
        }

        List<RosterEntry> roster = roster(classId);
        List<AssignedExam> assigned = assignedExams(classId);
        List<UUID> candidateIds = roster.stream().map(RosterEntry::candidateId).toList();
        List<UUID> versionIds = assigned.stream().map(AssignedExam::examVersionId).toList();

        List<SatAttempt> sat = candidateIds.isEmpty() || versionIds.isEmpty()
                ? List.of()
                : attempts.attemptsOf(candidateIds, versionIds);
        Map<UUID, AttemptBand> marks = sat.isEmpty()
                ? Map.of()
                : bands.bandsByAttempt(sat.stream().map(SatAttempt::attemptId).toList());

        Map<String, SatAttempt> latest = new HashMap<>();
        for (SatAttempt attempt : sat) {
            latest.merge(cellKey(attempt.candidateId(), attempt.examVersionId()), attempt,
                    ClassroomService::theOneToShow);
        }

        List<ResultCell> cells = new ArrayList<>();
        for (RosterEntry student : roster) {
            for (AssignedExam paper : assigned) {
                SatAttempt attempt = latest.get(cellKey(student.candidateId(), paper.examVersionId()));
                AttemptBand mark = attempt == null ? null : marks.get(attempt.attemptId());
                cells.add(new ResultCell(
                        student.candidateId(),
                        paper.examVersionId(),
                        attempt == null ? null : attempt.attemptId(),
                        attempt == null ? "NotStarted" : attempt.status(),
                        attempt == null ? null : attempt.submittedAtUtc(),
                        mark == null ? null : mark.band(),
                        mark == null ? null : mark.correctCount(),
                        mark == null ? null : mark.objectiveQuestionCount()));
            }
        }
        return Optional.of(new ClassResults(summarize(found.get()), roster, assigned, cells));
    }

    /**
     * Which of two attempts at the same paper the register shows: the one that
     * was finished most recently, and only an unfinished one if there is nothing
     * finished. A teacher wants the result, not whichever row came back first.
     */
    private static SatAttempt theOneToShow(SatAttempt left, SatAttempt right) {
        if (left.submittedAtUtc() == null) {
            return right.submittedAtUtc() == null ? left : right;
        }
        if (right.submittedAtUtc() == null) {
            return left;
        }
        return left.submittedAtUtc().isAfter(right.submittedAtUtc()) ? left : right;
    }

    // ---------------------------------------------------------------- student

    /** Empty when no class has that code, or when the class stopped taking students. */
    @Transactional
    public Optional<StudentClassView> join(UUID candidateId, String joinCode) {
        String normalized = Classroom.normalizeJoinCode(joinCode);
        Optional<Classroom> found = classes.findByJoinCode(normalized).filter(c -> !c.isArchived());
        if (found.isEmpty()) {
            return Optional.empty();
        }

        Classroom classroom = found.get();
        if (!members.existsByKeyClassIdAndKeyCandidateId(classroom.getId(), candidateId)) {
            members.save(new ClassMember(classroom.getId(), candidateId));
        }
        return Optional.of(studentView(classroom));
    }

    @Transactional(readOnly = true)
    public List<StudentClassView> forStudent(UUID candidateId) {
        List<UUID> classIds = members.findByKeyCandidateId(candidateId).stream()
                .map(ClassMember::getClassId).toList();
        if (classIds.isEmpty()) {
            return List.of();
        }
        return classes.findAllById(classIds).stream()
                .sorted(Comparator.comparing(Classroom::getCreatedAt).reversed())
                .map(this::studentView)
                .toList();
    }

    // ----------------------------------------------------------------- shared

    private String drawJoinCode() {
        for (int attempt = 0; attempt < JOIN_CODE_ATTEMPTS; attempt++) {
            String code = Classroom.newJoinCode();
            if (classes.findByJoinCode(code).isEmpty()) {
                return code;
            }
        }
        throw new IllegalStateException("Could not draw an unused class join code.");
    }

    private ClassSummary summarize(Classroom classroom) {
        return new ClassSummary(
                classroom.getId(),
                classroom.getName(),
                classroom.getJoinCode(),
                classroom.isArchived(),
                members.countByKeyClassId(classroom.getId()),
                assignments.countByKeyClassId(classroom.getId()),
                classroom.getCreatedAt());
    }

    private List<RosterEntry> roster(UUID classId) {
        List<ClassMember> membership = members.findByKeyClassIdOrderByJoinedAt(classId);
        if (membership.isEmpty()) {
            return List.of();
        }

        Map<UUID, CandidateSummary> people = candidates.candidatesById(
                membership.stream().map(ClassMember::getCandidateId).toList());
        return membership.stream().map(member -> {
            CandidateSummary person = people.get(member.getCandidateId());
            // A candidate the directory does not know is still in the class: the
            // row stays, unnamed, rather than the student vanishing from a roster
            // their teacher is counting.
            return new RosterEntry(
                    member.getCandidateId(),
                    person == null ? null : person.displayName(),
                    person == null ? null : person.email(),
                    member.getJoinedAt());
        }).toList();
    }

    private List<AssignedExam> assignedExams(UUID classId) {
        List<ClassAssignment> set = assignments.findByKeyClassIdOrderByAssignedAtDesc(classId);
        return label(set);
    }

    private List<AssignedExam> label(List<ClassAssignment> set) {
        if (set.isEmpty()) {
            return List.of();
        }
        Map<UUID, ExamSummary> named = exams.examsById(
                set.stream().map(ClassAssignment::getExamId).collect(Collectors.toSet()));
        return set.stream().map(assignment -> {
            ExamSummary exam = named.get(assignment.getExamId());
            return new AssignedExam(
                    assignment.getExamId(),
                    assignment.getExamVersionId(),
                    exam == null ? null : exam.code(),
                    exam == null ? null : exam.name(),
                    assignment.getAssignedAt());
        }).toList();
    }

    private StudentClassView studentView(Classroom classroom) {
        // No join code: a student's own view of a class is not a way to hand out
        // the door code for it.
        return new StudentClassView(
                classroom.getId(),
                classroom.getName(),
                classroom.isArchived(),
                assignedExams(classroom.getId()));
    }

    private static String cellKey(UUID candidateId, UUID examVersionId) {
        return candidateId + ":" + examVersionId;
    }

    /** Used by the membership contract; kept here so one class owns the queries. */
    Set<UUID> studentIdsOf(UUID teacherId) {
        return members.studentIdsOfTeacher(teacherId);
    }
}
