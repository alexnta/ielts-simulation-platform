package com.ielts.scoring.infrastructure;

import com.ielts.contracts.AttemptCandidateDirectory;
import com.ielts.contracts.CandidateAttemptDirectory;
import com.ielts.contracts.CandidateDirectory;
import com.ielts.contracts.CandidateDirectory.CandidateSummary;
import com.ielts.contracts.CatalogExamDirectory;
import com.ielts.contracts.CatalogExamDirectory.ExamSummary;
import com.ielts.contracts.IntegrationEventTypes;
import com.ielts.contracts.PlatformJson;
import com.ielts.contracts.ScoringContractVersions;
import com.ielts.contracts.ScoringContracts.WritingMarkedEventV1;
import com.ielts.contracts.ScoringContracts.WritingAnnotationV1;
import com.ielts.contracts.ScoringContracts.WritingCriterionFeedbackV1;
import com.ielts.contracts.ScoringContracts.WritingTaskMarkV1;
import com.ielts.outbox.OutboxSignal;
import com.ielts.scoring.domain.ScoringOutboxMessage;
import com.ielts.scoring.domain.WritingMarkingMode;
import com.ielts.scoring.domain.WritingMarkingStatus;
import com.ielts.scoring.domain.WritingAnnotation;
import com.ielts.scoring.domain.WritingSubmission;
import com.ielts.scoring.infrastructure.WritingMarkingViews.CriterionFeedback;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingAnnotationCommand;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingAnnotationView;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingMarkCommand;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingMarkResult;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingQueueAttempt;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingQueueExamOption;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingQueuePage;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingQueueTask;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingSubmissionDetails;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WritingMarkingService {

    private static final BigDecimal TWO = new BigDecimal("2");

    private final WritingSubmissionRepository writingSubmissions;
    private final ScoringOutboxRepository outbox;
    private final OutboxSignal outboxSignal;
    private final WritingAnnotationRepository annotations;
    private final AttemptCandidateDirectory attemptCandidates;
    /** The other direction: which attempts a set of students sat, to narrow a teacher's queue. */
    private final CandidateAttemptDirectory candidateAttempts;
    private final CandidateDirectory candidates;
    private final CatalogExamDirectory examDirectory;

    @PersistenceContext
    private EntityManager entityManager;

    public WritingMarkingService(
            WritingSubmissionRepository writingSubmissions,
            ScoringOutboxRepository outbox,
            OutboxSignal outboxSignal,
            WritingAnnotationRepository annotations,
            AttemptCandidateDirectory attemptCandidates,
            CandidateAttemptDirectory candidateAttempts,
            CandidateDirectory candidates,
            CatalogExamDirectory examDirectory) {
        this.writingSubmissions = writingSubmissions;
        this.outbox = outbox;
        this.outboxSignal = outboxSignal;
        this.annotations = annotations;
        this.attemptCandidates = attemptCandidates;
        this.candidateAttempts = candidateAttempts;
        this.candidates = candidates;
        this.examDirectory = examDirectory;
    }

    /**
     * Which candidate wrote this submission, for a caller deciding whether it may
     * be opened or marked at all. Empty when the submission is unknown or the
     * paper was sat by a walk-in.
     */
    @Transactional(readOnly = true)
    public Optional<UUID> candidateIdOf(UUID submissionId) {
        return writingSubmissions.findById(submissionId)
                .map(submission -> attemptCandidates
                        .candidateIdsByAttempt(List.of(submission.getAttemptId()))
                        .get(submission.getAttemptId()));
    }

    @Transactional(readOnly = true)
    public Optional<UUID> attemptIdOf(UUID submissionId) {
        return writingSubmissions.findById(submissionId).map(WritingSubmission::getAttemptId);
    }

    /**
     * Legacy unpaged marking queue, grouped by attempt and labelled with who sat
     * it. Kept for compatibility; larger cohorts should use {@link
     * #getQueuePage(String, UUID, String, Set, int, int)} so attempt ids are
     * selected before essay bodies are loaded.
     */
    @Transactional(readOnly = true)
    public List<WritingQueueAttempt> getQueue(String status, UUID examId, String search) {
        return getQueue(status, examId, search, null);
    }

    /**
     * The queue, optionally narrowed to a set of students.
     *
     * <p>{@code visibleCandidates} null means no narrowing — an administrator or
     * an editor marks for the whole deployment. A non-null set narrows to it,
     * and an <em>empty</em> set narrows to nothing: a teacher with no students
     * has an empty queue, which is the answer, not a reason to fall back to
     * showing them everyone's.
     *
     * <p>The narrowing happens before the read, not after it. A submission carries
     * an attempt id and no candidate, so the obvious implementation - project
     * every row, then drop the ones that are not this teacher's - means every
     * teacher's every request loads every essay in the deployment. Asking Attempt
     * which attempts those students sat turns it back into a query about them.
     * The exam and name filters stay where they are: those really do need the
     * projected row, and by then it is a page rather than a table.
     */
    @Transactional(readOnly = true)
    public List<WritingQueueAttempt> getQueue(
            String status, UUID examId, String search, Set<UUID> visibleCandidates) {
        // An empty set is a real answer - a teacher with no students has an empty
        // queue - and must not fall through to the unnarrowed read below.
        Set<UUID> theirAttempts = null;
        if (visibleCandidates != null) {
            if (visibleCandidates.isEmpty()) {
                return List.of();
            }
            theirAttempts = candidateAttempts.attemptIdsOf(visibleCandidates);
            if (theirAttempts.isEmpty()) {
                return List.of();
            }
        }

        WritingMarkingStatus parsed = WritingMarkingStatus.parseOrNull(status);
        List<WritingSubmission> matched = readMatching(parsed, theirAttempts);

        Set<UUID> attemptIds = new LinkedHashSet<>();
        matched.forEach(item -> attemptIds.add(item.getAttemptId()));
        if (attemptIds.isEmpty()) {
            return List.of();
        }

        List<WritingSubmission> everyTask = writingSubmissions.findByAttemptIdIn(attemptIds);
        MarkingContext context = resolveContext(everyTask);

        Map<UUID, List<WritingSubmission>> byAttempt = new LinkedHashMap<>();
        for (WritingSubmission item : everyTask) {
            byAttempt.computeIfAbsent(item.getAttemptId(), key -> new ArrayList<>()).add(item);
        }

        String needle = search == null || search.isBlank() ? null : search.trim().toLowerCase(Locale.ROOT);
        List<WritingQueueAttempt> queue = new ArrayList<>();
        for (List<WritingSubmission> tasks : byAttempt.values()) {
            WritingQueueAttempt attempt = projectAttempt(tasks, context);
            if (examId != null && !examId.equals(attempt.examId())) {
                continue;
            }
            if (needle != null && !matches(attempt, needle)) {
                continue;
            }
            // The query above already restricted the read to this teacher's
            // students. This stays as the check that decides it: a walk-in
            // sitting has no candidate, is in nobody's class, and must never
            // appear even if the narrowing above is ever loosened.
            if (visibleCandidates != null
                    && (attempt.candidateId() == null || !visibleCandidates.contains(attempt.candidateId()))) {
                continue;
            }
            queue.add(attempt);
        }

        // Work that still needs doing comes first, and within that the paper
        // that has been waiting longest.
        queue.sort(Comparator
                .comparing((WritingQueueAttempt item) -> item.markedTaskCount() >= item.taskCount())
                .thenComparing(WritingQueueAttempt::submittedAtUtc));
        return List.copyOf(queue);
    }


    /**
     * Paged variant of the queue. The page is chosen at the attempt/sitting
     * level first, then every Writing task for those attempts is loaded. This
     * keeps Task 1 and Task 2 together while avoiding the old full essay-table
     * read for ordinary status/exam/teacher narrowing.
     *
     * <p>The free-text filter still has to resolve candidate and exam labels via
     * the existing module contracts. Without denormalising those labels into
     * Scoring, the bounded compromise is to scan only lightweight submission
     * metadata (ids, exam ids and timestamps, not essay bodies), filter that
     * labelled identity list, and load essay text only for the requested page.
     */
    @Transactional(readOnly = true)
    public WritingQueuePage getQueuePage(
            String status, UUID examId, String search, Set<UUID> visibleCandidates, int page, int size) {
        Set<UUID> theirAttempts = null;
        if (visibleCandidates != null) {
            if (visibleCandidates.isEmpty()) {
                return new WritingQueuePage(List.of(), page, size, 0, List.of());
            }
            theirAttempts = candidateAttempts.attemptIdsOf(visibleCandidates);
            if (theirAttempts.isEmpty()) {
                return new WritingQueuePage(List.of(), page, size, 0, List.of());
            }
        }

        return getQueuePageForAttempts(status, examId, search, theirAttempts, page, size);
    }

    /** Classroom authorization supplies a bounded set of sittings, not global role claims. */
    @Transactional(readOnly = true)
    public WritingQueuePage getQueuePageForAttempts(
            String status, UUID examId, String search, Set<UUID> theirAttempts, int page, int size) {
        if (theirAttempts != null && theirAttempts.isEmpty()) {
            return new WritingQueuePage(List.of(), page, size, 0, List.of());
        }
        WritingMarkingStatus parsed = WritingMarkingStatus.parseOrNull(status);
        String needle = search == null || search.isBlank() ? null : search.trim().toLowerCase(Locale.ROOT);
        List<UUID> pageAttemptIds;
        long totalCount;
        if (needle == null) {
            totalCount = countMatchingAttemptIds(parsed, examId, theirAttempts);
            pageAttemptIds = readMatchingAttemptIds(parsed, examId, theirAttempts, page, size);
        } else {
            List<QueueAttemptMetadata> labelled = readMatchingAttemptMetadata(parsed, examId, theirAttempts);
            MarkingContext context = resolveContext(labelled.stream().map(QueueAttemptMetadata::attemptId).toList(),
                    labelled.stream().map(QueueAttemptMetadata::examId).collect(Collectors.toCollection(LinkedHashSet::new)));
            List<UUID> filtered = labelled.stream()
                    .filter(item -> matches(item, context, needle))
                    .map(QueueAttemptMetadata::attemptId)
                    .toList();
            totalCount = filtered.size();
            long offset = (long) page * size;
            int from = offset >= filtered.size() ? filtered.size() : (int) offset;
            int to = Math.min(from + size, filtered.size());
            pageAttemptIds = filtered.subList(from, to);
        }

        return new WritingQueuePage(
                loadQueueAttempts(pageAttemptIds), page, size, totalCount, examOptions(theirAttempts));
    }


    /**
     * Distinct exams that have Writing submissions visible to this marker. This
     * facet intentionally ignores status/search/exam/page filters: it is the
     * complete set the dropdown can narrow to within the caller's teacher scope.
     */
    private List<WritingQueueExamOption> examOptions(Set<UUID> onlyAttempts) {
        QueryParts parts = matchingAttemptSql(
                "select distinct ws.exam_id from scoring.writing_submissions ws",
                null, null, onlyAttempts, " order by ws.exam_id asc");
        Query query = entityManager.createNativeQuery(parts.sql());
        bind(query, parts, null, null, onlyAttempts);
        @SuppressWarnings("unchecked")
        List<UUID> examIds = (List<UUID>) query.getResultList();
        Map<UUID, ExamSummary> labels = examDirectory.examsById(examIds);
        return examIds.stream()
                .map(id -> new WritingQueueExamOption(id, examLabel(id, labels.get(id))))
                .sorted(Comparator.comparing(WritingQueueExamOption::label))
                .toList();
    }

    private static String examLabel(UUID id, ExamSummary exam) {
        if (exam == null) {
            return id.toString();
        }
        if (exam.code() == null || exam.code().isBlank()) {
            return exam.name() == null || exam.name().isBlank() ? id.toString() : exam.name();
        }
        return exam.name() == null || exam.name().isBlank() ? exam.code() : exam.code() + " — " + exam.name();
    }

    private List<WritingQueueAttempt> loadQueueAttempts(List<UUID> attemptIds) {
        if (attemptIds.isEmpty()) {
            return List.of();
        }
        Map<UUID, Integer> order = new HashMap<>();
        for (int index = 0; index < attemptIds.size(); index++) {
            order.put(attemptIds.get(index), index);
        }

        List<WritingSubmission> tasks = writingSubmissions.findByAttemptIdIn(attemptIds);
        MarkingContext context = resolveContext(tasks);
        Map<UUID, List<WritingSubmission>> byAttempt = new LinkedHashMap<>();
        for (WritingSubmission task : tasks) {
            byAttempt.computeIfAbsent(task.getAttemptId(), key -> new ArrayList<>()).add(task);
        }
        return byAttempt.values().stream()
                .map(items -> projectAttempt(items, context))
                .sorted(Comparator.comparingInt(item -> order.getOrDefault(item.attemptId(), Integer.MAX_VALUE)))
                .toList();
    }

    private long countMatchingAttemptIds(WritingMarkingStatus status, UUID examId, Set<UUID> onlyAttempts) {
        QueryParts parts = matchingAttemptSql(
                "select count(*) from (select ws.attempt_id from scoring.writing_submissions ws",
                status, examId, onlyAttempts,
                " group by ws.attempt_id) counted");
        Query query = entityManager.createNativeQuery(parts.sql());
        bind(query, parts, status, examId, onlyAttempts);
        Object value = query.getSingleResult();
        return ((Number) value).longValue();
    }

    @SuppressWarnings("unchecked")
    private List<UUID> readMatchingAttemptIds(
            WritingMarkingStatus status, UUID examId, Set<UUID> onlyAttempts, int page, int size) {
        QueryParts parts = matchingAttemptSql(
                "select ws.attempt_id from scoring.writing_submissions ws",
                status, examId, onlyAttempts,
                " group by ws.attempt_id"
                        + " order by (select bool_and(all_ws.status = 'Marked')"
                        + " from scoring.writing_submissions all_ws where all_ws.attempt_id = ws.attempt_id) asc,"
                        + " min(ws.submitted_at_utc) asc, ws.attempt_id asc"
                        + " limit :limit offset :offset");
        Query query = entityManager.createNativeQuery(parts.sql());
        bind(query, parts, status, examId, onlyAttempts);
        query.setParameter("limit", size);
        query.setParameter("offset", (long) page * size);
        return (List<UUID>) query.getResultList();
    }

    private List<QueueAttemptMetadata> readMatchingAttemptMetadata(
            WritingMarkingStatus status, UUID examId, Set<UUID> onlyAttempts) {
        QueryParts parts = matchingAttemptSql(
                "select ws.attempt_id,"
                        + " (array_agg(ws.exam_id order by ws.submitted_at_utc asc))[1]"
                        + " from scoring.writing_submissions ws",
                status, examId, onlyAttempts,
                " group by ws.attempt_id"
                        + " order by (select bool_and(all_ws.status = 'Marked')"
                        + " from scoring.writing_submissions all_ws where all_ws.attempt_id = ws.attempt_id) asc,"
                        + " min(ws.submitted_at_utc) asc, ws.attempt_id asc");
        Query query = entityManager.createNativeQuery(parts.sql());
        bind(query, parts, status, examId, onlyAttempts);
        List<?> rows = query.getResultList();
        List<QueueAttemptMetadata> result = new ArrayList<>();
        for (Object row : rows) {
            Object[] columns = (Object[]) row;
            result.add(new QueueAttemptMetadata((UUID) columns[0], (UUID) columns[1]));
        }
        return result;
    }

    private QueryParts matchingAttemptSql(
            String select, WritingMarkingStatus status, UUID examId, Set<UUID> onlyAttempts, String suffix) {
        StringBuilder sql = new StringBuilder(select).append(" where 1 = 1");
        boolean hasStatus = status != null;
        boolean hasExam = examId != null;
        boolean hasAttempts = onlyAttempts != null;
        if (hasStatus) {
            sql.append(" and ws.status = :status");
        }
        if (hasExam) {
            sql.append(" and ws.exam_id = :examId");
        }
        if (hasAttempts) {
            sql.append(" and ws.attempt_id in (:attemptIds)");
        }
        sql.append(suffix);
        return new QueryParts(sql.toString(), hasStatus, hasExam, hasAttempts);
    }

    private void bind(Query query, QueryParts parts, WritingMarkingStatus status, UUID examId, Set<UUID> onlyAttempts) {
        if (parts.hasStatus()) {
            query.setParameter("status", status.displayName());
        }
        if (parts.hasExam()) {
            query.setParameter("examId", examId);
        }
        if (parts.hasAttempts()) {
            query.setParameter("attemptIds", onlyAttempts);
        }
    }

    private boolean matches(QueueAttemptMetadata item, MarkingContext context, String needle) {
        CandidateSummary candidate = context.candidatesByAttempt().get(item.attemptId());
        ExamSummary exam = context.examsById().get(item.examId());
        return (candidate != null && (contains(candidate.displayName(), needle) || contains(candidate.email(), needle)))
                || (exam != null && (contains(exam.code(), needle) || contains(exam.name(), needle)));
    }

    private record QueueAttemptMetadata(UUID attemptId, UUID examId) {
    }

    private record QueryParts(String sql, boolean hasStatus, boolean hasExam, boolean hasAttempts) {
    }

    /**
     * The queue's read, restricted to a set of attempts when there is one. Four
     * repository methods rather than two because a status filter and a teacher
     * narrowing can each be present or not, and building predicates for that in
     * a Specification would be less readable than saying it.
     */
    private List<WritingSubmission> readMatching(WritingMarkingStatus status, Set<UUID> onlyAttempts) {
        if (onlyAttempts == null) {
            return status == null
                    ? writingSubmissions.findAllByOrderByStatusAscSubmittedAtUtcAsc()
                    : writingSubmissions.findByStatusOrderBySubmittedAtUtcAsc(status);
        }
        return status == null
                ? writingSubmissions.findByAttemptIdInOrderByStatusAscSubmittedAtUtcAsc(onlyAttempts)
                : writingSubmissions.findByStatusAndAttemptIdInOrderBySubmittedAtUtcAsc(status, onlyAttempts);
    }

    private static boolean matches(WritingQueueAttempt attempt, String needle) {
        return contains(attempt.candidateName(), needle)
                || contains(attempt.candidateEmail(), needle)
                || contains(attempt.examCode(), needle)
                || contains(attempt.examName(), needle);
    }

    private static boolean contains(String value, String needle) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needle);
    }

    @Transactional(readOnly = true)
    public Optional<WritingSubmissionDetails> get(UUID id) {
        return writingSubmissions.findById(id).map(this::projectWithContext);
    }

    @Transactional
    public WritingMarkResult mark(UUID id, WritingMarkCommand command, String markedBy) {
        Optional<WritingSubmission> found = writingSubmissions.findById(id);
        if (found.isEmpty()) {
            return new WritingMarkResult("NotFound", null, List.of("Writing submission not found."));
        }

        WritingSubmission submission = found.get();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        try {
            if ("Criteria".equalsIgnoreCase(command.mode())) {
                if (command.taskAchievement() == null || command.coherenceCohesion() == null
                        || command.lexicalResource() == null || command.grammaticalRange() == null) {
                    return new WritingMarkResult(
                            "Rejected", null, List.of("Criteria marking requires all four bands."));
                }
                submission.markByCriteria(
                        command.taskAchievement(),
                        command.coherenceCohesion(),
                        command.lexicalResource(),
                        command.grammaticalRange(),
                        command.feedback(),
                        writeCriterionFeedback(command.criterionFeedback()),
                        markedBy,
                        now);
            } else if ("Overall".equalsIgnoreCase(command.mode())) {
                if (command.overallBand() == null) {
                    return new WritingMarkResult(
                            "Rejected", null, List.of("Overall marking requires an overall band."));
                }
                submission.markOverall(command.overallBand(), command.feedback(), markedBy, now);
            } else {
                return new WritingMarkResult("Rejected", null, List.of("Mode must be 'Criteria' or 'Overall'."));
            }
        } catch (IllegalArgumentException exception) {
            return new WritingMarkResult("Rejected", null, List.of(exception.getMessage()));
        }

        writingSubmissions.save(submission);
        publishWhenAttemptComplete(submission.getAttemptId(), now);
        outboxSignal.notifyAfterCommit(ScoringOutboxStore.STORE_KEY);
        return new WritingMarkResult("Marked", projectWithContext(submission), List.of());
    }

    /**
     * The candidate sees a Writing band only once every task of the attempt has
     * been marked, so the event goes out on the mark that completes the attempt.
     */
    private void publishWhenAttemptComplete(UUID attemptId, OffsetDateTime now) {
        List<WritingSubmission> tasks = writingSubmissions.findByAttemptId(attemptId);
        if (tasks.isEmpty() || tasks.stream().anyMatch(item -> item.getStatus() != WritingMarkingStatus.MARKED)) {
            return;
        }

        if (outbox.existsByAggregateIdAndEventType(attemptId, IntegrationEventTypes.WRITING_MARKED)) {
            return;
        }

        // Every note across the attempt in one read, so publishing does not issue a
        // query per task.
        Map<UUID, List<WritingAnnotationV1>> notesByTask = annotations
                .findByWritingSubmissionIdIn(tasks.stream().map(WritingSubmission::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(
                        WritingAnnotation::getWritingSubmissionId,
                        Collectors.mapping(
                                item -> new WritingAnnotationV1(item.getQuote(), item.getComment()),
                                Collectors.toList())));

        List<WritingTaskMarkV1> marks = tasks.stream()
                .sorted(Comparator.comparingInt(WritingSubmission::getTaskNumber))
                .map(item -> new WritingTaskMarkV1(
                        item.getQuestionId(),
                        item.getTaskNumber(),
                        item.getWordCount(),
                        item.getMode() == null ? WritingMarkingMode.OVERALL.displayName() : item.getMode().displayName(),
                        item.getTaskAchievement(),
                        item.getCoherenceCohesion(),
                        item.getLexicalResource(),
                        item.getGrammaticalRange(),
                        item.getOverallBand() == null ? BigDecimal.ZERO : item.getOverallBand(),
                        item.getFeedback(),
                        item.getMarkedAtUtc() == null ? now : item.getMarkedAtUtc(),
                        toEventFeedback(readCriterionFeedback(item.getCriterionFeedbackJson())),
                        notesByTask.getOrDefault(item.getId(), List.of())))
                .toList();

        // IELTS weights Task 2 double when combining the two Writing tasks.
        BigDecimal weighted = BigDecimal.ZERO;
        BigDecimal weight = BigDecimal.ZERO;
        for (WritingTaskMarkV1 mark : marks) {
            BigDecimal taskWeight = mark.taskNumber() >= 2 ? TWO : BigDecimal.ONE;
            weighted = weighted.add(mark.overallBand().multiply(taskWeight));
            weight = weight.add(taskWeight);
        }
        BigDecimal overall = WritingSubmission.roundToHalfBand(weight.signum() == 0
                ? BigDecimal.ZERO
                : weighted.divide(weight, 10, RoundingMode.HALF_UP));

        UUID eventId = UUID.randomUUID();
        WritingMarkedEventV1 payload = new WritingMarkedEventV1(
                eventId,
                IntegrationEventTypes.WRITING_MARKED,
                ScoringContractVersions.WRITING_MARKED_V1,
                now,
                eventId,
                eventId,
                attemptId,
                attemptId,
                overall,
                marks);

        outbox.save(new ScoringOutboxMessage(
                eventId,
                payload.eventType(),
                payload.schemaVersion(),
                attemptId,
                now,
                PlatformJson.MAPPER.writeValueAsString(payload),
                null,
                null));
    }

    /**
     * Who sat these papers and which exams they came from, resolved in one pass.
     *
     * <p>Scoring owns none of this. It asks Attempt whose an attempt is,
     * Candidate who that person is, and Catalog what the exam is called, all by
     * batch — a page of fifty papers must not become a hundred and fifty round
     * trips.
     */
    private MarkingContext resolveContext(List<WritingSubmission> submissions) {
        Set<UUID> attemptIds = new LinkedHashSet<>();
        Set<UUID> examIds = new LinkedHashSet<>();
        for (WritingSubmission item : submissions) {
            attemptIds.add(item.getAttemptId());
            examIds.add(item.getExamId());
        }
        return resolveContext(attemptIds, examIds);
    }

    private MarkingContext resolveContext(Collection<UUID> attemptIds, Collection<UUID> examIds) {
        Map<UUID, UUID> candidateIdByAttempt = attemptCandidates.candidateIdsByAttempt(attemptIds);
        Map<UUID, CandidateSummary> byCandidateId =
                candidates.candidatesById(new LinkedHashSet<>(candidateIdByAttempt.values()));

        Map<UUID, CandidateSummary> byAttempt = new HashMap<>();
        candidateIdByAttempt.forEach((attemptId, candidateId) -> {
            CandidateSummary summary = byCandidateId.get(candidateId);
            if (summary != null) {
                byAttempt.put(attemptId, summary);
            }
        });

        return new MarkingContext(byAttempt, examDirectory.examsById(examIds));
    }

    /**
     * The names a marker sees around an essay. An attempt is absent from
     * {@code candidatesByAttempt} when nobody signed in to sit it, which is a
     * walk-in sitting rather than missing data.
     */
    private record MarkingContext(
            Map<UUID, CandidateSummary> candidatesByAttempt,
            Map<UUID, ExamSummary> examsById) {
    }

    /**
     * Adds a note against a quoted piece of an essay. Refused once the paper has
     * been marked would be wrong — a second marker moderating a mark is exactly
     * when notes are most wanted — so it is allowed at any point.
     */
    @Transactional
    public Optional<WritingAnnotationView> annotate(
            UUID submissionId, WritingAnnotationCommand command, String createdBy) {
        if (writingSubmissions.findById(submissionId).isEmpty()) {
            return Optional.empty();
        }

        WritingAnnotation annotation = new WritingAnnotation(
                UUID.randomUUID(),
                submissionId,
                command.quote(),
                command.prefix(),
                command.suffix(),
                command.comment(),
                createdBy,
                OffsetDateTime.now(ZoneOffset.UTC));
        annotations.save(annotation);
        return Optional.of(toView(annotation));
    }

    /** True when the annotation existed and belonged to that submission. */
    @Transactional
    public boolean removeAnnotation(UUID submissionId, UUID annotationId) {
        Optional<WritingAnnotation> found = annotations.findById(annotationId)
                .filter(item -> item.getWritingSubmissionId().equals(submissionId));
        found.ifPresent(annotations::delete);
        return found.isPresent();
    }

    private static WritingAnnotationView toView(WritingAnnotation annotation) {
        return new WritingAnnotationView(
                annotation.getId(),
                annotation.getQuote(),
                annotation.getPrefix(),
                annotation.getSuffix(),
                annotation.getComment(),
                annotation.getCreatedBy(),
                annotation.getCreatedAt());
    }

    /**
     * Null rather than an object of four nulls, so "no comments" stays one state.
     *
     * <p>Each field is trimmed to null as well. The form sends an empty string for
     * a box the marker never typed in, and storing that would put `""` in front of
     * a candidate as though something had been written about that criterion.
     */
    private static String writeCriterionFeedback(CriterionFeedback feedback) {
        if (feedback == null || feedback.isEmpty()) {
            return null;
        }
        return PlatformJson.MAPPER.writeValueAsString(new CriterionFeedback(
                trimToNull(feedback.taskAchievement()),
                trimToNull(feedback.coherenceCohesion()),
                trimToNull(feedback.lexicalResource()),
                trimToNull(feedback.grammaticalRange())));
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static WritingCriterionFeedbackV1 toEventFeedback(CriterionFeedback feedback) {
        return feedback == null ? null : new WritingCriterionFeedbackV1(
                feedback.taskAchievement(),
                feedback.coherenceCohesion(),
                feedback.lexicalResource(),
                feedback.grammaticalRange());
    }

    private static CriterionFeedback readCriterionFeedback(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return PlatformJson.MAPPER.readValue(json, CriterionFeedback.class);
        } catch (RuntimeException exception) {
            // A row written before this column existed, or by a future shape.
            // A marker's comment is not worth failing the whole screen over.
            return null;
        }
    }

    private WritingSubmissionDetails projectWithContext(WritingSubmission item) {
        List<WritingSubmission> tasks = writingSubmissions.findByAttemptId(item.getAttemptId());
        if (tasks.isEmpty()) {
            tasks = List.of(item);
        }
        return project(
                item,
                tasks,
                resolveContext(tasks),
                annotations.findByWritingSubmissionIdOrderByCreatedAtAsc(item.getId()).stream()
                        .map(WritingMarkingService::toView)
                        .toList());
    }

    private static WritingQueueAttempt projectAttempt(List<WritingSubmission> tasks, MarkingContext context) {
        List<WritingSubmission> ordered = tasks.stream()
                .sorted(Comparator.comparingInt(WritingSubmission::getTaskNumber))
                .toList();
        WritingSubmission first = ordered.get(0);

        int marked = (int) ordered.stream()
                .filter(item -> item.getStatus() == WritingMarkingStatus.MARKED)
                .count();
        CandidateSummary candidate = context.candidatesByAttempt().get(first.getAttemptId());
        ExamSummary exam = context.examsById().get(first.getExamId());

        return new WritingQueueAttempt(
                first.getAttemptId(),
                first.getExamId(),
                first.getExamVersionId(),
                exam == null ? null : exam.code(),
                exam == null ? null : exam.name(),
                candidate == null ? null : candidate.candidateId(),
                candidate == null ? null : candidate.displayName(),
                candidate == null ? null : candidate.email(),
                // The attempt was sat once; the earliest task stamp is when.
                ordered.stream()
                        .map(WritingSubmission::getSubmittedAtUtc)
                        .min(Comparator.naturalOrder())
                        .orElse(first.getSubmittedAtUtc()),
                marked == 0 ? WritingMarkingStatus.PENDING_REVIEW.displayName()
                        : marked == ordered.size() ? WritingMarkingStatus.MARKED.displayName()
                        : "PartiallyMarked",
                ordered.size(),
                marked,
                ordered.stream().map(WritingMarkingService::projectTask).toList());
    }

    private static WritingQueueTask projectTask(WritingSubmission item) {
        return new WritingQueueTask(
                item.getId(),
                item.getTaskNumber(),
                item.getWordCount(),
                item.getSubmittedAtUtc(),
                item.getStatus().displayName(),
                item.getOverallBand(),
                item.getMarkedAtUtc(),
                item.getMarkedBy());
    }

    private static WritingSubmissionDetails project(
            WritingSubmission item,
            List<WritingSubmission> attemptTasks,
            MarkingContext context,
            List<WritingAnnotationView> notes) {
        CandidateSummary candidate = context.candidatesByAttempt().get(item.getAttemptId());
        ExamSummary exam = context.examsById().get(item.getExamId());

        return new WritingSubmissionDetails(
                item.getId(),
                item.getAttemptId(),
                item.getExamId(),
                item.getExamVersionId(),
                item.getQuestionId(),
                item.getTaskNumber(),
                item.getEssayText(),
                item.getWordCount(),
                item.getSubmittedAtUtc(),
                item.getStatus().displayName(),
                item.getMode() == null ? null : item.getMode().displayName(),
                item.getTaskAchievement(),
                item.getCoherenceCohesion(),
                item.getLexicalResource(),
                item.getGrammaticalRange(),
                item.getOverallBand(),
                item.getFeedback(),
                item.getMarkedBy(),
                item.getMarkedAtUtc(),
                exam == null ? null : exam.code(),
                exam == null ? null : exam.name(),
                candidate == null ? null : candidate.candidateId(),
                candidate == null ? null : candidate.displayName(),
                candidate == null ? null : candidate.email(),
                attemptTasks.stream()
                        .sorted(Comparator.comparingInt(WritingSubmission::getTaskNumber))
                        .map(WritingMarkingService::projectTask)
                        .toList(),
                readCriterionFeedback(item.getCriterionFeedbackJson()),
                notes);
    }
}
