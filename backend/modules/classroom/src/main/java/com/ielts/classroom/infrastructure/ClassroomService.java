package com.ielts.classroom.infrastructure;

import com.ielts.classroom.domain.ClassAssignment;
import com.ielts.classroom.domain.ClassInvitation;
import com.ielts.classroom.domain.ClassMember;
import com.ielts.classroom.domain.Classroom;
import com.ielts.classroom.infrastructure.ClassroomViews.AssignedExam;
import com.ielts.classroom.infrastructure.ClassroomViews.ClassDetails;
import com.ielts.classroom.infrastructure.ClassroomViews.ClassResults;
import com.ielts.classroom.infrastructure.ClassroomViews.ClassSummary;
import com.ielts.classroom.infrastructure.ClassroomViews.InvitationCreated;
import com.ielts.classroom.infrastructure.ClassroomViews.InvitationPreview;
import com.ielts.classroom.infrastructure.ClassroomViews.InvitationSummary;
import com.ielts.classroom.infrastructure.ClassroomViews.ResultCell;
import com.ielts.classroom.infrastructure.ClassroomViews.RosterEntry;
import com.ielts.classroom.infrastructure.ClassroomViews.StudentClassView;
import com.ielts.classroom.infrastructure.ClassroomViews.WorkspaceClassDetails;
import com.ielts.classroom.infrastructure.ClassroomViews.WorkspaceClassSummary;
import com.ielts.contracts.AttemptBandDirectory;
import com.ielts.contracts.AttemptBandDirectory.AttemptBand;
import com.ielts.contracts.CandidateAttemptDirectory;
import com.ielts.contracts.CandidateAttemptDirectory.SatAttempt;
import com.ielts.contracts.CandidateDirectory;
import com.ielts.contracts.CandidateDirectory.CandidateSummary;
import com.ielts.contracts.CatalogAccess;
import com.ielts.contracts.CatalogExamDirectory;
import com.ielts.contracts.CatalogExamDirectory.ExamSummary;
import com.ielts.contracts.ClassActor;
import com.ielts.contracts.StaffDirectory;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClassroomService {

    private static final int JOIN_CODE_ATTEMPTS = 10;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ClassroomRepository classes;
    private final ClassMemberRepository members;
    private final ClassAssignmentRepository assignments;
    private final ClassInvitationRepository invitations;
    private final CandidateDirectory candidates;
    private final CatalogExamDirectory exams;
    private final CandidateAttemptDirectory attempts;
    private final AttemptBandDirectory bands;
    private final Optional<CatalogAccess> catalogAccess;
    private final Optional<StaffDirectory> staffDirectory;

    public ClassroomService(
            ClassroomRepository classes,
            ClassMemberRepository members,
            ClassAssignmentRepository assignments,
            ClassInvitationRepository invitations,
            CandidateDirectory candidates,
            CatalogExamDirectory exams,
            CandidateAttemptDirectory attempts,
            AttemptBandDirectory bands,
            Optional<CatalogAccess> catalogAccess,
            Optional<StaffDirectory> staffDirectory) {
        this.classes = classes;
        this.members = members;
        this.assignments = assignments;
        this.invitations = invitations;
        this.candidates = candidates;
        this.exams = exams;
        this.attempts = attempts;
        this.bands = bands;
        this.catalogAccess = catalogAccess;
        this.staffDirectory = staffDirectory;
    }

    @Transactional
    public ClassSummary create(UUID teacherId, String name) {
        ClassActor owner = new ClassActor(ClassMember.STAFF, teacherId, false);
        return summarize(createForActor(owner, name));
    }

    @Transactional
    public WorkspaceClassSummary createWorkspace(ClassActor owner, String name) {
        return workspaceSummary(createForActor(owner, name), ClassMember.OWNER);
    }

    private Classroom createForActor(ClassActor owner, String name) {
        String validName = Classroom.requireName(name);
        UUID legacyTeacherId = ClassMember.STAFF.equals(owner.kind()) ? owner.id() : null;
        Classroom created = new Classroom(UUID.randomUUID(), validName, legacyTeacherId, drawJoinCode());
        classes.save(created);
        members.save(new ClassMember(created.getId(), owner.kind(), owner.id(), ClassMember.OWNER));
        return created;
    }

    @Transactional(readOnly = true)
    public List<ClassSummary> forTeacher(UUID teacherId) {
        return classes.findAllById(members.teachingClassIds(ClassMember.STAFF, teacherId)).stream()
                .sorted(Comparator.comparing(Classroom::getCreatedAt).reversed())
                .map(this::summarize)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ClassSummary> all() {
        return classes.findAllByOrderByCreatedAtDesc().stream().map(this::summarize).toList();
    }

    @Transactional(readOnly = true)
    public Optional<UUID> ownerOf(UUID classId) {
        return members.findByKeyClassIdOrderByJoinedAt(classId).stream()
                .filter(ClassMember::isOwner)
                .map(ClassMember::getActorId)
                .findFirst();
    }

    @Transactional(readOnly = true)
    public Optional<ClassDetails> details(UUID classId) {
        return classes.findById(classId).map(classroom -> new ClassDetails(summarize(classroom), studentRoster(classId), assignedExams(classId)));
    }

    @Transactional(readOnly = true)
    public List<WorkspaceClassSummary> workspaceClasses(ClassActor actor) {
        if (actor == null) {
            return List.of();
        }
        if (actor.administrator()) {
            return classes.findAllByOrderByCreatedAtDesc().stream()
                    .map(c -> workspaceSummary(c, ClassMember.OWNER)).toList();
        }
        List<ClassMember> mine = members.findByKeyActorKindAndKeyActorId(actor.kind(), actor.id());
        Map<UUID, String> roles = mine.stream().collect(Collectors.toMap(ClassMember::getClassId, ClassMember::getRole, (a, b) -> a));
        if (roles.isEmpty()) {
            return List.of();
        }
        return classes.findAllById(roles.keySet()).stream()
                .sorted(Comparator.comparing(Classroom::getCreatedAt).reversed())
                .map(c -> workspaceSummary(c, roles.get(c.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<WorkspaceClassDetails> workspaceDetails(UUID classId, ClassActor actor) {
        return classes.findById(classId).flatMap(classroom -> roleOf(classId, actor)
                .map(role -> new WorkspaceClassDetails(classroom.getId(), classroom.getName(), role,
                        classroom.isArchived(), assignedExams(classId), canTeachRole(role) ? roster(classId) : List.of())));
    }

    @Transactional
    public Optional<ClassSummary> rename(UUID classId, String name) {
        return classes.findById(classId).map(classroom -> {
            classroom.rename(name);
            classes.save(classroom);
            return summarize(classroom);
        });
    }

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
            if (archived) classroom.archive(); else classroom.reopen();
            classes.save(classroom);
            return summarize(classroom);
        });
    }

    @Transactional
    public boolean assign(UUID classId, UUID examId, UUID examVersionId, UUID assignedBy) {
        return assign(classId, examId, examVersionId, new ClassActor(ClassMember.STAFF, assignedBy, false));
    }

    @Transactional
    public boolean assign(UUID classId, UUID examId, UUID examVersionId, ClassActor actor) {
        Optional<Classroom> classroom = classes.findById(classId).filter(c -> !c.isArchived());
        if (classroom.isEmpty() || !canTeach(classId, actor)) {
            return false;
        }
        if (catalogAccess.isEmpty() || !catalogAccess.get().mayAssign(examId, examVersionId, classId, actor)) {
            return false;
        }
        assignments.save(new ClassAssignment(classId, examId, examVersionId, actor.kind(), actor.id()));
        return true;
    }

    @Transactional
    public boolean unassign(UUID classId, UUID examVersionId, ClassActor actor) {
        if (!isMutable(classId) || !canTeach(classId, actor)) {
            return false;
        }
        assignments.deleteById(new ClassAssignment.Key(classId, examVersionId));
        return true;
    }

    @Transactional
    public void unassign(UUID classId, UUID examVersionId) {
        assignments.deleteById(new ClassAssignment.Key(classId, examVersionId));
    }

    @Transactional
    public void removeStudent(UUID classId, UUID candidateId) {
        members.deleteById(new ClassMember.Key(classId, ClassMember.CANDIDATE, candidateId));
    }

    @Transactional
    public boolean removeMember(UUID classId, String actorKind, UUID actorId, ClassActor actor) {
        if (!isMutable(classId) || !canManage(classId, actor)) {
            return false;
        }
        Optional<ClassMember> member = members.findByKeyClassIdAndKeyActorKindAndKeyActorId(classId, actorKind, actorId);
        if (member.isEmpty() || member.get().isOwner()) {
            return false;
        }
        members.delete(member.get());
        return true;
    }

    @Transactional
    public boolean changeRole(UUID classId, String actorKind, UUID actorId, String role, ClassActor actor) {
        if (!isMutable(classId) || !canManage(classId, actor) || ClassMember.OWNER.equals(role)
                || (ClassMember.STUDENT.equals(role) && !ClassMember.CANDIDATE.equals(actorKind))) {
            return false;
        }
        Optional<ClassMember> member = members.findByKeyClassIdAndKeyActorKindAndKeyActorId(classId, actorKind, actorId);
        if (member.isEmpty() || member.get().isOwner()) {
            return false;
        }
        member.get().changeRole(role);
        members.save(member.get());
        return true;
    }

    @Transactional
    public Optional<InvitationCreated> invite(UUID classId, String role, ClassActor issuer) {
        String requested = ClassMember.requireRole(role);
        if (ClassMember.OWNER.equals(requested) || !isMutable(classId)) {
            return Optional.empty();
        }
        Optional<String> issuerRole = roleOf(classId, issuer);
        boolean allowed = issuer.administrator() || issuerRole.filter(ClassMember.OWNER::equals).isPresent()
                || (issuerRole.filter(ClassMember.TEACHER::equals).isPresent() && ClassMember.STUDENT.equals(requested));
        if (!allowed) {
            return Optional.empty();
        }
        OffsetDateTime expiresAt = OffsetDateTime.now(ZoneOffset.UTC).plusDays(7);
        String token = randomToken();
        ClassInvitation invitation = new ClassInvitation(UUID.randomUUID(), classId, hash(token), requested,
                issuer.kind(), issuer.id(), expiresAt);
        invitations.save(invitation);
        return Optional.of(new InvitationCreated(invitation.getId(), token, requested, expiresAt));
    }


    @Transactional(readOnly = true)
    public List<InvitationSummary> invitations(UUID classId, ClassActor actor) {
        if (!canManageExisting(classId, actor)) {
            return List.of();
        }
        return invitations.findByClassIdOrderByCreatedAtDesc(classId).stream()
                .map(i -> new InvitationSummary(i.getId(), i.getRole(), i.getIssuedByKind(), i.getIssuedById(),
                        i.getExpiresAt(), i.getAcceptedAt(), i.getRevokedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<InvitationPreview> previewInvitation(String token) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return invitations.findByTokenHash(hash(token))
                .filter(i -> i.isOpenAt(now))
                .flatMap(i -> classes.findById(i.getClassId())
                        .filter(c -> !c.isArchived())
                        .map(c -> new InvitationPreview(c.getId(), c.getName(), i.getRole(), i.getExpiresAt())));
    }

    @Transactional
    public Optional<WorkspaceClassDetails> acceptInvitation(String token, ClassActor actor) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Optional<ClassInvitation> found = invitations.findByTokenHashForUpdate(hash(token));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        ClassInvitation invitation = found.get();
        if (invitation.wasAcceptedBy(actor.kind(), actor.id())) {
            return workspaceDetails(invitation.getClassId(), actor);
        }
        if (!invitation.isOpenAt(now) || !isMutable(invitation.getClassId())) {
            return Optional.empty();
        }
        if (ClassMember.STUDENT.equals(invitation.getRole()) && !ClassMember.CANDIDATE.equals(actor.kind())) {
            return Optional.empty();
        }
        if (!canInviteRole(invitation.getClassId(), invitation.getIssuedByKind(), invitation.getIssuedById(), invitation.getRole())) {
            return Optional.empty();
        }
        Optional<ClassMember> existing = members.findByKeyClassIdAndKeyActorKindAndKeyActorId(invitation.getClassId(), actor.kind(), actor.id());
        if (existing.isEmpty()) {
            members.save(new ClassMember(invitation.getClassId(), actor.kind(), actor.id(), invitation.getRole()));
        }
        invitation.accept(actor.kind(), actor.id(), now);
        invitations.save(invitation);
        return workspaceDetails(invitation.getClassId(), actor);
    }

    @Transactional
    public boolean revokeInvitation(UUID classId, UUID invitationId, ClassActor actor) {
        Optional<ClassInvitation> found = invitations.findById(invitationId);
        if (found.isEmpty() || !found.get().getClassId().equals(classId)
                || !isMutable(classId) || !canManage(classId, actor)) {
            return false;
        }
        found.get().revoke(OffsetDateTime.now(ZoneOffset.UTC));
        invitations.save(found.get());
        return true;
    }

    @Transactional(readOnly = true)
    public Optional<ClassResults> results(UUID classId) {
        Optional<Classroom> found = classes.findById(classId);
        if (found.isEmpty()) return Optional.empty();
        List<RosterEntry> roster = roster(classId).stream()
                .filter(r -> ClassMember.STUDENT.equals(r.role()) && ClassMember.CANDIDATE.equals(r.actorKind()))
                .toList();
        List<AssignedExam> assigned = assignedExams(classId);
        List<UUID> candidateIds = roster.stream().map(RosterEntry::candidateId).toList();
        List<UUID> versionIds = assigned.stream().map(AssignedExam::examVersionId).toList();
        List<SatAttempt> sat = candidateIds.isEmpty() || versionIds.isEmpty() ? List.of() : attempts.attemptsOf(candidateIds, versionIds);
        Map<UUID, AttemptBand> marks = sat.isEmpty() ? Map.of() : bands.bandsByAttempt(sat.stream().map(SatAttempt::attemptId).toList());
        Map<String, SatAttempt> latest = new HashMap<>();
        for (SatAttempt attempt : sat) {
            latest.merge(cellKey(attempt.candidateId(), attempt.examVersionId()), attempt, ClassroomService::theOneToShow);
        }
        List<ResultCell> cells = new ArrayList<>();
        for (RosterEntry student : roster) {
            for (AssignedExam paper : assigned) {
                SatAttempt attempt = latest.get(cellKey(student.candidateId(), paper.examVersionId()));
                AttemptBand mark = attempt == null ? null : marks.get(attempt.attemptId());
                cells.add(new ResultCell(student.candidateId(), paper.examVersionId(),
                        attempt == null ? null : attempt.attemptId(), attempt == null ? "NotStarted" : attempt.status(),
                        attempt == null ? null : attempt.submittedAtUtc(), mark == null ? null : mark.band(),
                        mark == null ? null : mark.correctCount(), mark == null ? null : mark.objectiveQuestionCount()));
            }
        }
        return Optional.of(new ClassResults(summarize(found.get()), roster, assigned, cells));
    }

    private static SatAttempt theOneToShow(SatAttempt left, SatAttempt right) {
        if (left.submittedAtUtc() == null) return right.submittedAtUtc() == null ? left : right;
        if (right.submittedAtUtc() == null) return left;
        return left.submittedAtUtc().isAfter(right.submittedAtUtc()) ? left : right;
    }

    @Transactional
    public Optional<StudentClassView> join(UUID candidateId, String joinCode) {
        String normalized = Classroom.normalizeJoinCode(joinCode);
        Optional<Classroom> found = classes.findByJoinCode(normalized).filter(c -> !c.isArchived());
        if (found.isEmpty()) return Optional.empty();
        Classroom classroom = found.get();
        if (!members.existsByKeyClassIdAndKeyActorKindAndKeyActorId(classroom.getId(), ClassMember.CANDIDATE, candidateId)) {
            members.save(new ClassMember(classroom.getId(), candidateId));
        }
        return Optional.of(studentView(classroom));
    }

    @Transactional(readOnly = true)
    public List<StudentClassView> forStudent(UUID candidateId) {
        List<UUID> classIds = members.findByKeyActorKindAndKeyActorId(ClassMember.CANDIDATE, candidateId).stream()
                .filter(m -> ClassMember.STUDENT.equals(m.getRole()))
                .map(ClassMember::getClassId).toList();
        if (classIds.isEmpty()) return List.of();
        return classes.findAllById(classIds).stream().sorted(Comparator.comparing(Classroom::getCreatedAt).reversed())
                .map(this::studentView).toList();
    }

    @Transactional(readOnly = true)
    public Optional<String> roleOf(UUID classId, ClassActor actor) {
        if (actor == null) return Optional.empty();
        if (actor.administrator() && classes.existsById(classId)) return Optional.of(ClassMember.OWNER);
        return members.findByKeyClassIdAndKeyActorKindAndKeyActorId(classId, actor.kind(), actor.id())
                .map(ClassMember::getRole);
    }

    @Transactional(readOnly = true)
    public boolean canView(UUID classId, ClassActor actor) {
        return classes.findById(classId).filter(c -> !c.isArchived()).isPresent() && roleOf(classId, actor).isPresent();
    }

    @Transactional(readOnly = true)
    public boolean canTeach(UUID classId, ClassActor actor) {
        return isMutable(classId) && roleOf(classId, actor).map(ClassroomService::canTeachRole).orElse(false);
    }

    @Transactional(readOnly = true)
    public boolean canReview(UUID classId, ClassActor actor) {
        return roleOf(classId, actor).map(ClassroomService::canTeachRole).orElse(false);
    }

    @Transactional(readOnly = true)
    public boolean canManage(UUID classId, ClassActor actor) {
        return isMutable(classId) && canManageExisting(classId, actor);
    }

    @Transactional(readOnly = true)
    public boolean canManageExisting(UUID classId, ClassActor actor) {
        return roleOf(classId, actor).map(ClassMember.OWNER::equals).orElse(false);
    }

    private boolean canInviteRole(UUID classId, String issuerKind, UUID issuerId, String role) {
        return roleOf(classId, new ClassActor(issuerKind, issuerId, false))
                .map(issuerRole -> ClassMember.OWNER.equals(issuerRole)
                        || (ClassMember.TEACHER.equals(issuerRole) && ClassMember.STUDENT.equals(role)))
                .orElse(false);
    }

    private boolean isMutable(UUID classId) {
        return classes.findById(classId).filter(c -> !c.isArchived()).isPresent();
    }

    private static boolean canTeachRole(String role) {
        return ClassMember.OWNER.equals(role) || ClassMember.TEACHER.equals(role);
    }

    private String drawJoinCode() {
        for (int attempt = 0; attempt < JOIN_CODE_ATTEMPTS; attempt++) {
            String code = Classroom.newJoinCode();
            if (classes.findByJoinCode(code).isEmpty()) return code;
        }
        throw new IllegalStateException("Could not draw an unused class join code.");
    }

    private ClassSummary summarize(Classroom classroom) {
        return new ClassSummary(classroom.getId(), classroom.getName(), classroom.getJoinCode(), classroom.isArchived(),
                members.countByKeyClassIdAndRole(classroom.getId(), ClassMember.STUDENT),
                assignments.countByKeyClassId(classroom.getId()), classroom.getCreatedAt());
    }

    private WorkspaceClassSummary workspaceSummary(Classroom classroom, String role) {
        return new WorkspaceClassSummary(classroom.getId(), classroom.getName(), role, classroom.isArchived(),
                members.countByKeyClassIdAndRole(classroom.getId(), ClassMember.STUDENT),
                assignments.countByKeyClassId(classroom.getId()), classroom.getCreatedAt());
    }

    private List<RosterEntry> studentRoster(UUID classId) {
        return roster(classId).stream()
                .filter(row -> ClassMember.CANDIDATE.equals(row.actorKind()) && ClassMember.STUDENT.equals(row.role()))
                .toList();
    }

    private List<RosterEntry> roster(UUID classId) {
        List<ClassMember> membership = members.findByKeyClassIdOrderByJoinedAt(classId);
        if (membership.isEmpty()) return List.of();
        List<UUID> candidateIds = membership.stream()
                .filter(m -> ClassMember.CANDIDATE.equals(m.getActorKind()))
                .map(ClassMember::getActorId).toList();
        Map<UUID, CandidateSummary> people = candidates.candidatesById(candidateIds);
        List<UUID> staffIds = membership.stream()
                .filter(m -> ClassMember.STAFF.equals(m.getActorKind()))
                .map(ClassMember::getActorId)
                .toList();
        Map<UUID, String> staffEmails = staffDirectory.map(directory -> directory.emailsById(staffIds)).orElse(Map.of());
        return membership.stream().map(member -> {
            CandidateSummary person = ClassMember.CANDIDATE.equals(member.getActorKind()) ? people.get(member.getActorId()) : null;
            String staffEmail = ClassMember.STAFF.equals(member.getActorKind()) ? staffEmails.get(member.getActorId()) : null;
            return new RosterEntry(member.getActorKind(), member.getActorId(), member.getRole(), member.getCandidateId(),
                    person == null ? staffEmail : person.displayName(), person == null ? staffEmail : person.email(), member.getJoinedAt());
        }).toList();
    }

    private List<AssignedExam> assignedExams(UUID classId) {
        return label(assignments.findByKeyClassIdOrderByAssignedAtDesc(classId));
    }

    private List<AssignedExam> label(List<ClassAssignment> set) {
        if (set.isEmpty()) return List.of();
        Map<UUID, ExamSummary> named = exams.examsById(set.stream().map(ClassAssignment::getExamId).collect(Collectors.toSet()));
        return set.stream().map(assignment -> {
            ExamSummary exam = named.get(assignment.getExamId());
            return new AssignedExam(assignment.getExamId(), assignment.getExamVersionId(),
                    exam == null ? null : exam.code(), exam == null ? null : exam.name(), assignment.getAssignedAt());
        }).toList();
    }

    private StudentClassView studentView(Classroom classroom) {
        return new StudentClassView(classroom.getId(), classroom.getName(), classroom.isArchived(), assignedExams(classroom.getId()));
    }

    private static String cellKey(UUID candidateId, UUID examVersionId) { return candidateId + ":" + examVersionId; }

    Set<UUID> studentIdsOf(UUID teacherId) { return members.studentIdsOfTeacher(teacherId); }

    private static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((token == null ? "" : token).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
