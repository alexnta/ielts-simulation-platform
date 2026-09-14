package com.ielts.attempt.infrastructure;

import com.ielts.attempt.domain.Attempt;
import com.ielts.attempt.domain.AttemptMutations.AnswerMutation;
import com.ielts.attempt.domain.AttemptMutations.BufferedAttemptState;
import com.ielts.attempt.domain.AttemptMutations.MutationAcceptance;
import com.ielts.attempt.domain.AttemptMutations.ReviewMutation;
import com.ielts.attempt.domain.AttemptMutations.SubmissionResult;
import com.ielts.attempt.domain.AttemptOutboxMessage;
import com.ielts.attempt.domain.AttemptStatus;
import com.ielts.attempt.infrastructure.AttemptViews.AnswerBatchResult;
import com.ielts.attempt.infrastructure.AttemptViews.AttemptHistoryEntry;
import com.ielts.attempt.infrastructure.AttemptViews.AttemptView;
import com.ielts.attempt.infrastructure.AttemptViews.CreateAttemptCommand;
import com.ielts.attempt.infrastructure.AttemptViews.SaveAnswersCommand;
import com.ielts.attempt.infrastructure.AttemptViews.SubmitAttemptCommand;
import com.ielts.attempt.infrastructure.AttemptViews.SubmitAttemptResult;
import com.ielts.contracts.CatalogExamSnapshot.ExamQuestionSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.ExamSectionSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.PublishedExamSnapshot;
import com.ielts.contracts.CatalogExamSnapshotProvider;
import com.ielts.contracts.CatalogAccess;
import com.ielts.contracts.IntegrationEventTypes;
import com.ielts.contracts.PlatformJson;
import com.ielts.outbox.OutboxSignal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;

@Service
public class AttemptService {

    /** The event Attempt publishes on submit. */
    public record AttemptSubmittedEventV1(
            UUID eventId,
            String eventType,
            int schemaVersion,
            OffsetDateTime occurredAtUtc,
            UUID correlationId,
            UUID causationId,
            UUID aggregateId,
            String submissionJson) {
    }

    private static final TypeReference<Map<String, JsonNode>> ANSWERS = new TypeReference<>() {
    };
    private static final TypeReference<Map<String, Boolean>> FLAGS = new TypeReference<>() {
    };
    private static final TypeReference<Map<String, Long>> SEQUENCES = new TypeReference<>() {
    };

    private final AttemptRepository attempts;
    private final AttemptOutboxRepository outbox;
    private final CatalogExamSnapshotProvider catalog;
    private final CatalogAccess catalogAccess;
    private final AttemptRedisBuffer redisBuffer;
    private final AttemptBufferFlusher bufferFlusher;
    private final OutboxSignal outboxSignal;
    /**
     * Used instead of {@code @Transactional} on the two paths below, because both
     * are reached from another method of this class: Spring's proxy does not see a
     * call a bean makes to itself, so the annotation would silently do nothing and
     * the row lock would be released the moment it was taken.
     */
    private final TransactionTemplate inTransaction;

    public AttemptService(
            AttemptRepository attempts,
            AttemptOutboxRepository outbox,
            CatalogExamSnapshotProvider catalog,
            CatalogAccess catalogAccess,
            AttemptRedisBuffer redisBuffer,
            AttemptBufferFlusher bufferFlusher,
            OutboxSignal outboxSignal,
            TransactionTemplate inTransaction) {
        this.attempts = attempts;
        this.outbox = outbox;
        this.catalog = catalog;
        this.catalogAccess = catalogAccess;
        this.redisBuffer = redisBuffer;
        this.bufferFlusher = bufferFlusher;
        this.outboxSignal = outboxSignal;
        this.inTransaction = inTransaction;
    }

    @Transactional
    public Optional<AttemptView> create(CreateAttemptCommand command) {
        if (!catalogAccess.mayStart(command.examId(), command.examVersionId(), command.candidateId())) {
            return Optional.empty();
        }
        Optional<PublishedExamSnapshot> found =
                catalog.getPublishedExamSnapshot(command.examId(), command.examVersionId());
        if (found.isEmpty()) {
            return Optional.empty();
        }

        PublishedExamSnapshot snapshot = found.get();
        String sectionType = command.sectionType() == null || command.sectionType().isBlank()
                ? snapshot.sections().get(0).type()
                : command.sectionType().trim();
        if (snapshot.sections().stream().noneMatch(section -> section.type().equalsIgnoreCase(sectionType))) {
            return Optional.empty();
        }

        Attempt attempt = Attempt.create(
                command.candidateName(), snapshot, sectionType, OffsetDateTime.now(ZoneOffset.UTC));
        if (command.candidateId() != null) {
            attempt.attachToCandidate(command.candidateId());
        }
        attempts.save(attempt);
        return Optional.of(toView(attempt, snapshot));
    }

    /** A candidate's own attempts, newest first. Never another candidate's. */
    @Transactional(readOnly = true)
    public List<AttemptHistoryEntry> history(UUID candidateId) {
        return attempts.findByCandidateIdOrderByCreatedAtDesc(candidateId).stream()
                .map(attempt -> new AttemptHistoryEntry(
                        attempt.getId(),
                        attempt.getExamId(),
                        attempt.getExamVersionId(),
                        attempt.getSectionType(),
                        attempt.getStatus().displayName(),
                        attempt.getCreatedAt(),
                        attempt.getStartedAtUtc(),
                        attempt.getSubmittedAtUtc(),
                        attempt.getTestSessionId()))
                .toList();
    }

    @Transactional
    public Optional<AttemptView> start(UUID attemptId, UUID callerCandidateId) {
        Optional<Attempt> found = attempts.findById(attemptId);
        if (found.isEmpty() || !found.get().isAccessibleBy(callerCandidateId)) {
            return Optional.empty();
        }

        Attempt attempt = found.get();
        PublishedExamSnapshot snapshot = readSnapshot(attempt);
        ExamSectionSnapshot section = sectionOf(snapshot, attempt.getSectionType());
        attempt.start(OffsetDateTime.now(ZoneOffset.UTC), section.durationSeconds());
        attempts.save(attempt);
        return Optional.of(toView(attempt, snapshot));
    }

    /**
     * Someone else's attempt is answered as though it were not there, rather than
     * as forbidden: a caller must not be able to tell a wrong id from one that
     * belongs to another candidate.
     */
    @Transactional
    public Optional<AttemptView> get(UUID attemptId, UUID callerCandidateId) {
        Optional<Attempt> found = attempts.findById(attemptId);
        if (found.isEmpty() || !found.get().isAccessibleBy(callerCandidateId)) {
            return Optional.empty();
        }

        Attempt attempt = found.get();
        AttemptView view = toView(attempt, readSnapshot(attempt));
        return Optional.of(overlayBufferedState(attempt, view).orElse(view));
    }

    public Optional<AnswerBatchResult> saveAnswers(
            UUID attemptId, SaveAnswersCommand command, UUID callerCandidateId) {
        Optional<AnswerBatchResult> buffered = trySaveThroughBuffer(attemptId, command, callerCandidateId);
        if (buffered.isPresent()) {
            return buffered;
        }

        return saveAnswersDirect(attemptId, command, callerCandidateId);
    }

    private Optional<AnswerBatchResult> saveAnswersDirect(
            UUID attemptId, SaveAnswersCommand command, UUID callerCandidateId) {
        return inTransaction.execute(status -> applyDirect(attemptId, command, callerCandidateId));
    }

    private Optional<AnswerBatchResult> applyDirect(
            UUID attemptId, SaveAnswersCommand command, UUID callerCandidateId) {
        Optional<Attempt> found = attempts.findByIdForUpdate(attemptId);
        if (found.isEmpty() || !found.get().isAccessibleBy(callerCandidateId)) {
            return Optional.empty();
        }

        Attempt attempt = found.get();
        validateMutations(attempt, readSnapshot(attempt), command);
        MutationAcceptance acceptance = attempt.applyMutations(
                command.clientInstanceId(),
                command.sequence(),
                command.answerMutations(),
                command.reviewMutations(),
                OffsetDateTime.now(ZoneOffset.UTC));
        attempts.save(attempt);

        return Optional.of(new AnswerBatchResult(
                acceptance == MutationAcceptance.ACCEPTED,
                acceptance.displayName(),
                attempt.getStatus().displayName(),
                attempt.getLastAcceptedSequence()));
    }

    public Optional<SubmitAttemptResult> submit(
            UUID attemptId, SubmitAttemptCommand command, UUID callerCandidateId) {
        // Drain the buffer first, so the immutable submission snapshot carries every
        // mutation the server accepted rather than only the persisted ones.
        bufferFlusher.flushAttempt(attemptId);
        return inTransaction.execute(status -> submitLocked(attemptId, command, callerCandidateId));
    }

    private Optional<SubmitAttemptResult> submitLocked(
            UUID attemptId, SubmitAttemptCommand command, UUID callerCandidateId) {
        Optional<Attempt> found = attempts.findByIdForUpdate(attemptId);
        // Ending someone else's test is the one thing here that cannot be undone.
        if (found.isEmpty() || !found.get().isAccessibleBy(callerCandidateId)) {
            return Optional.empty();
        }

        Attempt attempt = found.get();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        SubmissionResult result = attempt.submit(command.idempotencyKey(), now);

        if (result == SubmissionResult.SUBMITTED) {
            enqueueSubmitted(attempt, now);
        }

        attempts.save(attempt);
        return Optional.of(new SubmitAttemptResult(
                result.displayName(),
                attempt.getStatus().displayName(),
                attempt.getSubmittedAtUtc(),
                attempt.getLastAcceptedSequence()));
    }

    /**
     * Hands the frozen submission to Scoring. The same envelope whether a
     * candidate pressed Submit or the clock ran out, because what is marked is
     * the same immutable snapshot either way.
     */
    private void enqueueSubmitted(Attempt attempt, OffsetDateTime occurredAtUtc) {
        UUID eventId = UUID.randomUUID();
        AttemptSubmittedEventV1 integrationEvent = new AttemptSubmittedEventV1(
                eventId,
                IntegrationEventTypes.ATTEMPT_SUBMITTED,
                1,
                occurredAtUtc,
                attempt.getId(),
                eventId,
                attempt.getId(),
                attempt.getSubmissionJson());
        outbox.save(new AttemptOutboxMessage(
                eventId,
                integrationEvent.eventType(),
                integrationEvent.schemaVersion(),
                attempt.getId(),
                occurredAtUtc,
                PlatformJson.MAPPER.writeValueAsString(integrationEvent),
                eventId.toString(),
                eventId.toString()));
        // Grade as soon as the submission is durable, not at the next idle poll.
        outboxSignal.notifyAfterCommit(AttemptOutboxStore.STORE_KEY);
    }

    /** Attempts past their deadline that still have no submission. */
    @Transactional(readOnly = true)
    public List<UUID> findSealableExpired(int limit) {
        return attempts.findSealableExpiredIds(OffsetDateTime.now(ZoneOffset.UTC), limit);
    }

    /**
     * Ends an attempt whose time ran out the same way a submit does: drain the
     * buffer so nothing accepted before the deadline is lost, freeze the answers,
     * and publish the event that gets them marked. Running out of time is how most
     * candidates finish a section, so it cannot be the one ending that produces no
     * result.
     *
     * <p>Returns whether this call sealed the attempt. A submit that commits first
     * wins the row lock and this becomes a no-op, so a candidate can never be
     * marked twice or have their own submission overwritten by the sweep.
     */
    public boolean sealExpiredAttempt(UUID attemptId) {
        bufferFlusher.flushAttempt(attemptId);
        return Boolean.TRUE.equals(inTransaction.execute(status -> sealLocked(attemptId)));
    }

    private boolean sealLocked(UUID attemptId) {
        Optional<Attempt> found = attempts.findByIdForUpdate(attemptId);
        if (found.isEmpty()) {
            return false;
        }

        Attempt attempt = found.get();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (!attempt.sealExpired(now)) {
            return false;
        }

        enqueueSubmitted(attempt, now);
        attempts.save(attempt);
        return true;
    }

    private AttemptView toView(Attempt attempt, PublishedExamSnapshot snapshot) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (attempt.getStatus() == AttemptStatus.IN_PROGRESS
                && attempt.getTargetEndAtUtc() != null
                && !attempt.getTargetEndAtUtc().isAfter(now)) {
            attempt.expire(now);
            attempts.save(attempt);
        }

        return new AttemptView(
                attempt.getId(),
                attempt.getCandidateName(),
                attempt.getStatus().displayName(),
                attempt.getExamId(),
                attempt.getExamVersionId(),
                attempt.getContentHash(),
                attempt.getSectionType(),
                now,
                attempt.getStartedAtUtc(),
                attempt.getTargetEndAtUtc(),
                snapshot,
                readMap(attempt.getAnswersJson(), ANSWERS),
                readMap(attempt.getReviewFlagsJson(), FLAGS),
                attempt.getLastAcceptedSequence());
    }

    /**
     * The write-behind path: validate against the immutable snapshot, check the
     * client's sequence against what Redis already holds, and acknowledge into the
     * buffer. Returns empty when buffering is unavailable, so the caller writes
     * straight to PostgreSQL instead.
     */
    private Optional<AnswerBatchResult> trySaveThroughBuffer(
            UUID attemptId, SaveAnswersCommand command, UUID callerCandidateId) {
        if (!redisBuffer.isAvailable()) {
            return Optional.empty();
        }

        try {
            Optional<Attempt> found = attempts.findById(attemptId);
            if (found.isEmpty() || !found.get().isAccessibleBy(callerCandidateId)) {
                return Optional.empty();
            }

            Attempt attempt = found.get();
            validateMutations(attempt, readSnapshot(attempt), command);
            if (attempt.getStatus() != AttemptStatus.IN_PROGRESS
                    || attempt.getTargetEndAtUtc() == null
                    || !attempt.getTargetEndAtUtc().isAfter(OffsetDateTime.now(ZoneOffset.UTC))) {
                return Optional.of(new AnswerBatchResult(
                        false, "Rejected", attempt.getStatus().displayName(), attempt.getLastAcceptedSequence()));
            }

            long bufferedSequence = redisBuffer.getClientSequence(attemptId, command.clientInstanceId());
            if (command.sequence() < bufferedSequence) {
                return Optional.of(bufferedSequenceResult(attempt, "Stale", bufferedSequence));
            }
            if (command.sequence() == bufferedSequence) {
                return Optional.of(bufferedSequenceResult(attempt, "Duplicate", bufferedSequence));
            }

            Map<String, JsonNode> answers = new LinkedHashMap<>();
            command.answerMutations().forEach(m -> answers.put(m.questionId().toString(), m.value()));
            Map<String, Boolean> reviewFlags = new LinkedHashMap<>();
            command.reviewMutations().forEach(m -> reviewFlags.put(m.questionId().toString(), m.isFlagged()));

            redisBuffer.bufferMutations(
                    attemptId, command.clientInstanceId(), command.sequence(), answers, reviewFlags);
            return Optional.of(new AnswerBatchResult(
                    true,
                    "Accepted",
                    attempt.getStatus().displayName(),
                    Math.max(attempt.getLastAcceptedSequence(), command.sequence()),
                    "Buffered"));
        } catch (IllegalArgumentException validation) {
            throw validation;
        } catch (RuntimeException redisFailure) {
            // Redis went away mid-request: fall back rather than fail the save.
            return Optional.empty();
        }
    }

    private static AnswerBatchResult bufferedSequenceResult(Attempt attempt, String outcome, long bufferedSequence) {
        long acceptedSequence = Math.max(attempt.getLastAcceptedSequence(), bufferedSequence);
        String durableState = acceptedSequence > attempt.getLastAcceptedSequence() ? "Buffered" : "Persisted";
        return new AnswerBatchResult(
                false,
                outcome,
                attempt.getStatus().displayName(),
                acceptedSequence,
                durableState);
    }

    /** Shows what the buffer holds but PostgreSQL has not caught up with yet. */
    private Optional<AttemptView> overlayBufferedState(Attempt attempt, AttemptView view) {
        if (attempt.getStatus() != AttemptStatus.IN_PROGRESS || !redisBuffer.isAvailable()) {
            return Optional.empty();
        }

        try {
            BufferedAttemptState state = redisBuffer.getLatestState(attempt.getId());
            if (state == null) {
                return Optional.empty();
            }

            Map<String, JsonNode> answers = new LinkedHashMap<>(view.answers());
            Map<String, Boolean> reviewFlags = new LinkedHashMap<>(view.reviewFlags());
            Map<String, Long> persisted = readMap(attempt.getClientSequencesJson(), SEQUENCES);
            boolean overlaid = false;
            long highestBuffered = 0;

            for (Map.Entry<String, Long> entry : state.clientSequences().entrySet()) {
                highestBuffered = Math.max(highestBuffered, entry.getValue());
                if (entry.getValue() <= persisted.getOrDefault(entry.getKey(), 0L)) {
                    continue;
                }

                overlaid = true;
                Map<String, JsonNode> clientAnswers = state.clientAnswers().get(entry.getKey());
                if (clientAnswers != null) {
                    answers.putAll(clientAnswers);
                }
                Map<String, Boolean> clientReviews = state.clientReviewFlags().get(entry.getKey());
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

            if (!overlaid) {
                return Optional.empty();
            }

            return Optional.of(new AttemptView(
                    view.attemptId(),
                    view.candidateName(),
                    view.status(),
                    view.examId(),
                    view.examVersionId(),
                    view.contentHash(),
                    view.sectionType(),
                    view.serverNowUtc(),
                    view.startedAtUtc(),
                    view.targetEndAtUtc(),
                    view.snapshot(),
                    answers,
                    reviewFlags,
                    Math.max(view.lastAcceptedSequence(), highestBuffered)));
        } catch (RuntimeException redisFailure) {
            return Optional.empty();
        }
    }

    private static PublishedExamSnapshot readSnapshot(Attempt attempt) {
        PublishedExamSnapshot snapshot =
                PlatformJson.MAPPER.readValue(attempt.getSnapshotJson(), PublishedExamSnapshot.class);
        if (snapshot == null || snapshot.sections().isEmpty()) {
            throw new IllegalStateException("Attempt snapshot is invalid.");
        }
        return snapshot;
    }

    private static ExamSectionSnapshot sectionOf(PublishedExamSnapshot snapshot, String sectionType) {
        return snapshot.sections().stream()
                .filter(section -> section.type().equalsIgnoreCase(sectionType))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Attempt section is not present in the snapshot."));
    }

    /**
     * Every batch is checked against the snapshot the attempt was created from, so a
     * client cannot answer a question that is not in its own section, or send a shape
     * the grader would not understand.
     */
    private static void validateMutations(Attempt attempt, PublishedExamSnapshot snapshot, SaveAnswersCommand command) {
        if (command.clientInstanceId() == null || command.clientInstanceId().isBlank()
                || command.clientInstanceId().length() > 128) {
            throw new IllegalArgumentException("Client instance ID must contain 1-128 characters.");
        }
        if (command.sequence() <= 0) {
            throw new IllegalArgumentException("Sequence must be positive. (Parameter 'command')");
        }

        ExamSectionSnapshot section = sectionOf(snapshot, attempt.getSectionType());
        Map<UUID, ExamQuestionSnapshot> questions = new HashMap<>();
        section.parts().forEach(part -> part.questionGroups()
                .forEach(group -> group.questions().forEach(question -> questions.put(question.id(), question))));

        if (hasDuplicates(command.answerMutations().stream().map(AnswerMutation::questionId).toList())
                || hasDuplicates(command.reviewMutations().stream().map(ReviewMutation::questionId).toList())) {
            throw new IllegalArgumentException("A question can occur only once per mutation type in a batch.");
        }

        for (AnswerMutation mutation : command.answerMutations()) {
            ExamQuestionSnapshot question = questions.get(mutation.questionId());
            if (question == null) {
                throw new IllegalArgumentException(
                        "Question " + mutation.questionId() + " is not part of the attempt section.");
            }
            validateAnswerValue(question.type(), mutation.value());
        }

        for (ReviewMutation mutation : command.reviewMutations()) {
            if (!questions.containsKey(mutation.questionId())) {
                throw new IllegalArgumentException(
                        "Question " + mutation.questionId() + " is not part of the attempt section.");
            }
        }
    }

    private static void validateAnswerValue(String questionType, JsonNode value) {
        boolean valid;
        if ("MultipleSelect".equals(questionType)) {
            valid = value.isArray() && allStrings(value);
        } else {
            valid = value.isString();
        }
        if (!valid) {
            throw new IllegalArgumentException("Answer value is invalid for question type " + questionType + ".");
        }
    }

    private static boolean allStrings(JsonNode array) {
        for (JsonNode item : array) {
            if (!item.isString()) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasDuplicates(List<UUID> questionIds) {
        Set<UUID> seen = new HashSet<>(questionIds);
        return seen.size() != questionIds.size();
    }

    private static <T> Map<String, T> readMap(String json, TypeReference<Map<String, T>> type) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        Map<String, T> value = PlatformJson.MAPPER.readValue(json, type);
        return value == null ? new LinkedHashMap<>() : new LinkedHashMap<>(value);
    }
}
