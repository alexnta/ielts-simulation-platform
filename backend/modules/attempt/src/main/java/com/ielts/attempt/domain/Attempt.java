package com.ielts.attempt.domain;

import com.ielts.attempt.domain.AttemptMutations.AnswerMutation;
import com.ielts.attempt.domain.AttemptMutations.BufferedAttemptState;
import com.ielts.attempt.domain.AttemptMutations.MutationAcceptance;
import com.ielts.attempt.domain.AttemptMutations.ReviewMutation;
import com.ielts.attempt.domain.AttemptMutations.SubmissionResult;
import com.ielts.contracts.CatalogExamSnapshot.PublishedExamSnapshot;
import com.ielts.contracts.PlatformJson;
import com.ielts.contracts.ScoringContractVersions;
import com.ielts.contracts.ScoringContracts.AttemptSubmissionSnapshotV1;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;

/**
 * One candidate sitting one section. The timer is the server's: the client is told
 * when the attempt ends and renders a countdown, but it is this deadline that
 * decides whether an answer is still accepted.
 */
@Entity
@Table(name = "attempts", schema = "attempt")
public class Attempt implements Persistable<UUID> {

    private static final TypeReference<Map<String, Long>> SEQUENCES = new TypeReference<>() {
    };
    private static final TypeReference<Map<String, JsonNode>> ANSWERS = new TypeReference<>() {
    };
    private static final TypeReference<Map<String, Boolean>> FLAGS = new TypeReference<>() {
    };

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "candidate_name", length = 200)
    private String candidateName;

    @Column(name = "exam_id", nullable = false)
    private UUID examId;

    @Column(name = "exam_version_id", nullable = false)
    private UUID examVersionId;

    @Column(name = "content_hash", nullable = false, length = 128)
    private String contentHash = "";

    @Column(name = "section_type", nullable = false, length = 32)
    private String sectionType = "";

    /** Set when this attempt is one section of a full sitting; null when standalone. */
    @Column(name = "test_session_id")
    private UUID testSessionId;

    /**
     * Whose attempt it is, when someone signed in to sit it. Null for an
     * anonymous sitting, which stays supported: an account buys a history, it is
     * not a condition of taking a test.
     */
    @Column(name = "candidate_id")
    private UUID candidateId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "snapshot_json", nullable = false)
    private String snapshotJson = "{}";

    @Convert(converter = AttemptEnumConverters.AttemptStatusConverter.class)
    @Column(name = "status", nullable = false, length = 32)
    private AttemptStatus status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "answers_json", nullable = false)
    private String answersJson = "{}";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "review_flags_json", nullable = false)
    private String reviewFlagsJson = "{}";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "client_sequences_json", nullable = false)
    private String clientSequencesJson = "{}";

    @Column(name = "last_accepted_sequence", nullable = false)
    private long lastAcceptedSequence;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "started_at_utc")
    private OffsetDateTime startedAtUtc;

    @Column(name = "target_end_at_utc")
    private OffsetDateTime targetEndAtUtc;

    @Column(name = "submitted_at_utc")
    private OffsetDateTime submittedAtUtc;

    @Column(name = "submit_idempotency_key", length = 128)
    private String submitIdempotencyKey;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "submission_json")
    private String submissionJson;

    protected Attempt() {
    }

    private Attempt(
            UUID id,
            String candidateName,
            PublishedExamSnapshot snapshot,
            String sectionType,
            OffsetDateTime createdAt) {
        this.id = id;
        this.newRecord = true;
        this.candidateName = candidateName;
        this.examId = snapshot.examId();
        this.examVersionId = snapshot.examVersionId();
        this.contentHash = snapshot.contentHash();
        this.sectionType = sectionType;
        this.snapshotJson = PlatformJson.MAPPER.writeValueAsString(snapshot);
        this.status = AttemptStatus.CREATED;
        this.createdAt = createdAt;
    }

    public static Attempt create(
            String candidateName,
            PublishedExamSnapshot snapshot,
            String sectionType,
            OffsetDateTime createdAt) {
        return new Attempt(UUID.randomUUID(), candidateName, snapshot, sectionType, createdAt);
    }

    public void attachToSession(UUID testSessionId) {
        this.testSessionId = testSessionId;
    }

    public void attachToCandidate(UUID candidateId) {
        this.candidateId = candidateId;
    }

    /**
     * Whether a caller may work on this attempt. An attempt sat without an
     * account belongs to nobody, and its id is the only thing its candidate
     * holds, so anyone with the id may use it. Once someone signed in it is
     * theirs alone: another caller holding the id must not be able to read their
     * answers or end their test for them.
     */
    public boolean isAccessibleBy(UUID callerCandidateId) {
        return candidateId == null || candidateId.equals(callerCandidateId);
    }

    public void start(OffsetDateTime now, int durationSeconds) {
        if (status == AttemptStatus.IN_PROGRESS) {
            return;
        }
        if (status != AttemptStatus.CREATED) {
            throw new IllegalStateException("Only a created attempt can start.");
        }

        this.status = AttemptStatus.IN_PROGRESS;
        this.startedAtUtc = now;
        this.targetEndAtUtc = now.plusSeconds(durationSeconds);
    }

    public void expire(OffsetDateTime now) {
        if (status == AttemptStatus.IN_PROGRESS && targetEndAtUtc != null && !targetEndAtUtc.isAfter(now)) {
            this.status = AttemptStatus.EXPIRED;
        }
    }

    /**
     * Freezes an attempt whose time ran out. Running out of time is the ordinary
     * way a section ends, not a failure: the answers the server accepted before
     * the deadline become the submission and are marked like any other, rather
     * than the candidate losing the whole sitting for not pressing a button.
     *
     * <p>The submission is stamped at the deadline, not at whenever this ran, so
     * a sweep that arrives late cannot make an attempt look as though it went on
     * past its own clock. Returns whether this call was the one that sealed it,
     * so exactly one caller writes the event.
     */
    public boolean sealExpired(OffsetDateTime now) {
        expire(now);
        if (status != AttemptStatus.EXPIRED || submissionJson != null || targetEndAtUtc == null) {
            return false;
        }

        this.submittedAtUtc = targetEndAtUtc;
        this.submissionJson = buildSubmissionJson(targetEndAtUtc);
        return true;
    }

    /**
     * Applies one client's batch. Sequences are per client instance, so two tabs of
     * the same attempt cannot silently overwrite each other: an older batch is
     * rejected as stale rather than applied out of order.
     */
    public MutationAcceptance applyMutations(
            String clientInstanceId,
            long sequence,
            Collection<AnswerMutation> answerMutations,
            Collection<ReviewMutation> reviewMutations,
            OffsetDateTime now) {
        if (status != AttemptStatus.IN_PROGRESS || targetEndAtUtc == null || !targetEndAtUtc.isAfter(now)) {
            expire(now);
            return MutationAcceptance.REJECTED;
        }
        if (clientInstanceId == null || clientInstanceId.isBlank()) {
            throw new IllegalArgumentException("clientInstanceId must not be blank");
        }
        if (sequence <= 0) {
            throw new IllegalArgumentException("sequence must be positive");
        }

        Map<String, Long> clientSequences = readMap(clientSequencesJson, SEQUENCES);
        long lastClientSequence = clientSequences.getOrDefault(clientInstanceId, 0L);
        if (sequence < lastClientSequence) {
            return MutationAcceptance.STALE;
        }
        if (sequence == lastClientSequence) {
            return MutationAcceptance.DUPLICATE;
        }

        Map<String, JsonNode> answers = readMap(answersJson, ANSWERS);
        for (AnswerMutation mutation : answerMutations) {
            answers.put(mutation.questionId().toString(), mutation.value());
        }

        Map<String, Boolean> reviewFlags = readMap(reviewFlagsJson, FLAGS);
        for (ReviewMutation mutation : reviewMutations) {
            if (mutation.isFlagged()) {
                reviewFlags.put(mutation.questionId().toString(), true);
            } else {
                reviewFlags.remove(mutation.questionId().toString());
            }
        }

        clientSequences.put(clientInstanceId, sequence);
        this.answersJson = PlatformJson.MAPPER.writeValueAsString(answers);
        this.reviewFlagsJson = PlatformJson.MAPPER.writeValueAsString(reviewFlags);
        this.clientSequencesJson = PlatformJson.MAPPER.writeValueAsString(clientSequences);
        this.lastAcceptedSequence = Math.max(lastAcceptedSequence, sequence);
        return MutationAcceptance.ACCEPTED;
    }

    /**
     * Applies write-behind state during a flush. These mutations were accepted
     * before the deadline, so an expiry in the meantime must not drop them. Each
     * client's batch lands only when its buffered sequence is strictly newer than
     * what is already stored, so a late flush cannot overwrite a newer answer.
     */
    public boolean applyBufferedState(BufferedAttemptState buffered) {
        // Never after a submission exists: the snapshot Scoring marks is immutable,
        // and answers landing behind it would no longer be what was graded.
        if (status == AttemptStatus.CREATED || submissionJson != null) {
            return false;
        }

        Map<String, Long> clientSequences = readMap(clientSequencesJson, SEQUENCES);
        Map<String, JsonNode> answers = readMap(answersJson, ANSWERS);
        Map<String, Boolean> reviewFlags = readMap(reviewFlagsJson, FLAGS);
        boolean changed = false;

        for (Map.Entry<String, Long> entry : buffered.clientSequences().entrySet()) {
            String clientInstanceId = entry.getKey();
            long sequence = entry.getValue();
            if (sequence <= clientSequences.getOrDefault(clientInstanceId, 0L)) {
                continue;
            }

            changed = true;
            clientSequences.put(clientInstanceId, sequence);
            this.lastAcceptedSequence = Math.max(lastAcceptedSequence, sequence);

            Map<String, JsonNode> clientAnswers = buffered.clientAnswers().get(clientInstanceId);
            if (clientAnswers != null) {
                answers.putAll(clientAnswers);
            }

            Map<String, Boolean> clientReviews = buffered.clientReviewFlags().get(clientInstanceId);
            if (clientReviews != null) {
                clientReviews.forEach((questionId, flagged) -> {
                    if (flagged) {
                        reviewFlags.put(questionId, true);
                    } else {
                        reviewFlags.remove(questionId);
                    }
                });
            }
        }

        if (!changed) {
            return false;
        }

        this.answersJson = PlatformJson.MAPPER.writeValueAsString(answers);
        this.reviewFlagsJson = PlatformJson.MAPPER.writeValueAsString(reviewFlags);
        this.clientSequencesJson = PlatformJson.MAPPER.writeValueAsString(clientSequences);
        return true;
    }

    /**
     * Freezes the answers into an immutable submission snapshot. Re-submitting with
     * the same key is a no-op; a different key on an already-submitted attempt is a
     * conflict rather than a second submission.
     */
    public SubmissionResult submit(String idempotencyKey, OffsetDateTime now) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("idempotencyKey must not be blank");
        }

        if (status == AttemptStatus.SUBMITTED) {
            return idempotencyKey.equals(submitIdempotencyKey)
                    ? SubmissionResult.DUPLICATE
                    : SubmissionResult.CONFLICT;
        }

        if (status != AttemptStatus.IN_PROGRESS || targetEndAtUtc == null || !targetEndAtUtc.isAfter(now)) {
            expire(now);
            return SubmissionResult.REJECTED;
        }

        this.status = AttemptStatus.SUBMITTED;
        this.submittedAtUtc = now;
        this.submitIdempotencyKey = idempotencyKey;
        this.submissionJson = buildSubmissionJson(now);
        return SubmissionResult.SUBMITTED;
    }

    /** The immutable record Scoring marks. Identical whether a candidate submitted or time did. */
    private String buildSubmissionJson(OffsetDateTime submittedAtUtc) {
        return PlatformJson.MAPPER.writeValueAsString(new AttemptSubmissionSnapshotV1(
                ScoringContractVersions.SUBMISSION_SNAPSHOT_V1,
                id,
                examId,
                examVersionId,
                contentHash,
                sectionType,
                submittedAtUtc,
                readMap(answersJson, ANSWERS),
                readMap(reviewFlagsJson, FLAGS),
                lastAcceptedSequence));
    }

    private static <T> Map<String, T> readMap(String json, TypeReference<Map<String, T>> type) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        Map<String, T> value = PlatformJson.MAPPER.readValue(json, type);
        return value == null ? new LinkedHashMap<>() : new LinkedHashMap<>(value);
    }

    @Override
    public UUID getId() {
        return id;
    }

    public String getCandidateName() {
        return candidateName;
    }

    public UUID getExamId() {
        return examId;
    }

    public UUID getExamVersionId() {
        return examVersionId;
    }

    public String getContentHash() {
        return contentHash;
    }

    public String getSectionType() {
        return sectionType;
    }

    public UUID getTestSessionId() {
        return testSessionId;
    }

    public UUID getCandidateId() {
        return candidateId;
    }

    public String getSnapshotJson() {
        return snapshotJson;
    }

    public AttemptStatus getStatus() {
        return status;
    }

    public String getAnswersJson() {
        return answersJson;
    }

    public String getReviewFlagsJson() {
        return reviewFlagsJson;
    }

    public String getClientSequencesJson() {
        return clientSequencesJson;
    }

    public long getLastAcceptedSequence() {
        return lastAcceptedSequence;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getStartedAtUtc() {
        return startedAtUtc;
    }

    public OffsetDateTime getTargetEndAtUtc() {
        return targetEndAtUtc;
    }

    public OffsetDateTime getSubmittedAtUtc() {
        return submittedAtUtc;
    }

    public String getSubmissionJson() {
        return submissionJson;
    }

    @Override
    public boolean isNew() {
        return newRecord;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.newRecord = false;
    }
}
