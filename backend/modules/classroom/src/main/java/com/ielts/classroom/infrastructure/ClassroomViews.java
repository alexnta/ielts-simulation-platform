package com.ielts.classroom.infrastructure;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** The shapes the classroom endpoints speak. No entity leaves this module. */
public final class ClassroomViews {

    private ClassroomViews() {
    }

    public record CreateClassRequest(String name) {
    }

    public record RenameClassRequest(String name) {
    }

    public record JoinRequest(String joinCode) {
    }

    public record AssignRequest(UUID examId, UUID examVersionId) {
    }

    public record ErrorResponse(String error) {
    }

    /** A class as a teacher's list shows it. */
    public record ClassSummary(
            UUID classId,
            String name,
            String joinCode,
            boolean archived,
            long studentCount,
            long assignmentCount,
            OffsetDateTime createdAt) {
    }

    /** A student in a roster: who they are, resolved through the Candidate module. */
    public record RosterEntry(UUID candidateId, String displayName, String email, OffsetDateTime joinedAt) {
    }

    /** A paper set for a class, labelled through the Catalog module. */
    public record AssignedExam(
            UUID examId,
            UUID examVersionId,
            String examCode,
            String examName,
            OffsetDateTime assignedAt) {
    }

    public record ClassDetails(
            ClassSummary classroom,
            List<RosterEntry> roster,
            List<AssignedExam> assignments) {
    }

    /**
     * One student against one assigned paper.
     *
     * <p>{@code attemptId} is null when they have not started it, which is the
     * answer a teacher opens this screen for. {@code band} is null while a paper
     * with Writing in it waits for a marker.
     */
    public record ResultCell(
            UUID candidateId,
            UUID examVersionId,
            UUID attemptId,
            String status,
            OffsetDateTime submittedAtUtc,
            BigDecimal band,
            Integer correctCount,
            Integer objectiveQuestionCount) {
    }

    /** The register: the roster down the side, the assigned papers across. */
    public record ClassResults(
            ClassSummary classroom,
            List<RosterEntry> roster,
            List<AssignedExam> assignments,
            List<ResultCell> cells) {
    }

    /** What a student sees of a class they are in. Never the join code of someone else's. */
    public record StudentClassView(
            UUID classId,
            String name,
            boolean archived,
            List<AssignedExam> assignments) {
    }
}
