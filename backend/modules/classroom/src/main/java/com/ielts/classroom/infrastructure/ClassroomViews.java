package com.ielts.classroom.infrastructure;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** The shapes the classroom endpoints speak. No entity leaves this module. */
public final class ClassroomViews {

    private ClassroomViews() {}

    public record CreateClassRequest(String name) {}
    public record RenameClassRequest(String name) {}
    public record JoinRequest(String joinCode) {}
    public record AssignRequest(UUID examId, UUID examVersionId) {}
    public record InviteRequest(String role) {}
    public record TokenRequest(String token) {}
    public record ChangeRoleRequest(String role) {}
    public record ErrorResponse(String error) {}

    /** A class as a teacher's legacy admin list shows it. */
    public record ClassSummary(UUID classId, String name, String joinCode, boolean archived,
            long studentCount, long assignmentCount, OffsetDateTime createdAt) {}

    /** A class as the signed-in workspace list shows it. */
    public record WorkspaceClassSummary(UUID classId, String name, String role, boolean archived,
            long studentCount, long assignmentCount, OffsetDateTime createdAt) {}

    /** A typed classroom member. Candidate students include candidateId for legacy consumers. */
    public record RosterEntry(String actorKind, UUID actorId, String role, UUID candidateId,
            String displayName, String email, OffsetDateTime joinedAt) {}

    /** A paper set for a class, labelled through the Catalog module. */
    public record AssignedExam(UUID examId, UUID examVersionId, String examCode, String examName,
            OffsetDateTime assignedAt) {}

    public record ClassDetails(ClassSummary classroom, List<RosterEntry> roster, List<AssignedExam> assignments) {}

    public record WorkspaceClassDetails(UUID classId, String name, String role, boolean archived,
            List<AssignedExam> assignments, List<RosterEntry> members) {}

    public record InvitationCreated(UUID invitationId, String token, String role, OffsetDateTime expiresAt) {}
    public record InvitationSummary(UUID invitationId, String role, String issuedByKind, UUID issuedById, OffsetDateTime expiresAt, OffsetDateTime acceptedAt, OffsetDateTime revokedAt) {}
    public record InvitationPreview(UUID classId, String className, String role, OffsetDateTime expiresAt) {}

    /** One student against one assigned paper. */
    public record ResultCell(UUID candidateId, UUID examVersionId, UUID attemptId, String status,
            OffsetDateTime submittedAtUtc, BigDecimal band, Integer correctCount, Integer objectiveQuestionCount) {}

    /** The register: the roster down the side, the assigned papers across. */
    public record ClassResults(ClassSummary classroom, List<RosterEntry> roster, List<AssignedExam> assignments,
            List<ResultCell> cells) {}

    /** What a student sees of a class they are in. Never the join code of someone else's. */
    public record StudentClassView(UUID classId, String name, boolean archived, List<AssignedExam> assignments) {}
}
