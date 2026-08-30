package com.ielts.scoring.domain;

import com.ielts.contracts.CatalogAnswerKeyProvider.CatalogQuestionAnswerKeyV1;
import com.ielts.contracts.ScoringContractVersions;
import com.ielts.contracts.ScoringContracts.AttemptSubmissionSnapshotV1;
import com.ielts.contracts.ScoringContracts.GradedAttemptResultV1;
import com.ielts.contracts.ScoringContracts.GradedQuestionOutcomeV1;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Marks the objective sections against schema V1 answer keys
 * ({@code { schemaVersion, acceptedAnswers }}).
 *
 * <p>Comparison is forgiving in the ways a paper marker is, and no further.
 * Space and letter case are ignored here; {@link AnswerEquivalence} then decides
 * whether two written answers are the same answer — an optional leading article,
 * a hyphen written as a space, a British spelling against an American one. A
 * spelling mistake is still a spelling mistake, a singular is not a plural, and
 * anything outside those rules still has to be listed in the key.
 *
 * <p>Option-based answers are compared exactly. A multiple-select answer is a set
 * of option ids, not English, and there is nothing about "B" to be equivalent to.
 */
public final class ObjectiveGrader {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ObjectiveGrader() {
    }

    public static GradedAttemptResultV1 grade(
            AttemptSubmissionSnapshotV1 submission,
            List<CatalogQuestionAnswerKeyV1> answerKeys,
            BandConversionTable bandConversion,
            OffsetDateTime gradedAtUtc) {
        List<CatalogQuestionAnswerKeyV1> keys = answerKeys.stream()
                .filter(key -> key.sectionType().equalsIgnoreCase(submission.sectionType()))
                .sorted(Comparator.comparingInt(CatalogQuestionAnswerKeyV1::number))
                .toList();

        List<GradedQuestionOutcomeV1> outcomes = new ArrayList<>(keys.size());
        int correct = 0;
        int answered = 0;
        int objective = 0;

        for (CatalogQuestionAnswerKeyV1 key : keys) {
            JsonNode answer = submission.answers() == null
                    ? null
                    : submission.answers().get(key.questionId().toString());
            GradedOutcome outcome = evaluate(key, answer);

            if (outcome != GradedOutcome.PENDING_MANUAL) {
                objective++;
                if (outcome != GradedOutcome.UNANSWERED) {
                    answered++;
                }
            }
            if (outcome == GradedOutcome.CORRECT) {
                correct++;
            }

            outcomes.add(new GradedQuestionOutcomeV1(
                    key.questionId(),
                    key.number(),
                    key.type(),
                    outcome != GradedOutcome.UNANSWERED,
                    outcome == GradedOutcome.CORRECT,
                    outcome.displayName()));
        }

        BigDecimal band = objective > 0
                ? bandConversion.convert(correct, objective).orElse(null)
                : null;

        return new GradedAttemptResultV1(
                ScoringContractVersions.GRADED_ATTEMPT_V1,
                submission.attemptId(),
                submission.examId(),
                submission.examVersionId(),
                submission.sectionType(),
                submission.contentHash(),
                correct,
                objective,
                answered,
                band,
                bandConversion.version(),
                bandConversion.isProvisional(),
                AnswerEquivalence.VERSION,
                gradedAtUtc,
                outcomes);
    }

    static GradedOutcome evaluate(CatalogQuestionAnswerKeyV1 key, JsonNode answer) {
        JsonNode acceptedAnswers = MAPPER.readTree(key.answerKeyJson()).get("acceptedAnswers");
        if (acceptedAnswers == null || !acceptedAnswers.isArray() || acceptedAnswers.isEmpty()) {
            // No key to mark against: an essay, or a question awaiting its key.
            return GradedOutcome.PENDING_MANUAL;
        }

        if (answer == null || isBlank(answer)) {
            return GradedOutcome.UNANSWERED;
        }

        boolean matched = isMultipleSelect(key.type())
                ? matchesCombination(answer, acceptedAnswers)
                : matchesSingle(answer, acceptedAnswers);
        return matched ? GradedOutcome.CORRECT : GradedOutcome.INCORRECT;
    }

    private static boolean matchesSingle(JsonNode answer, JsonNode acceptedAnswers) {
        if (!answer.isString()) {
            return false;
        }

        String normalized = normalize(answer.stringValue());
        for (JsonNode candidate : acceptedAnswers) {
            if (candidate.isString() && AnswerEquivalence.matches(normalized, normalize(candidate.stringValue()))) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesCombination(JsonNode answer, JsonNode acceptedAnswers) {
        if (!answer.isArray()) {
            return false;
        }

        List<String> selected = normalizedSorted(answer);
        for (JsonNode candidate : acceptedAnswers) {
            if (!candidate.isArray()) {
                continue;
            }
            // Compared element by element on sorted lists rather than as sets, so
            // ticking the same option twice cannot stand in for two options.
            if (selected.equals(normalizedSorted(candidate))) {
                return true;
            }
        }
        return false;
    }

    private static List<String> normalizedSorted(JsonNode array) {
        List<String> values = new ArrayList<>();
        for (JsonNode item : array) {
            if (item.isString()) {
                values.add(normalize(item.stringValue()));
            }
        }
        values.sort(Comparator.naturalOrder());
        return values;
    }

    static boolean isBlank(JsonNode value) {
        if (value.isString()) {
            return value.stringValue().isBlank();
        }
        if (value.isArray()) {
            for (JsonNode item : value) {
                if (!isBlank(item)) {
                    return false;
                }
            }
            return true;
        }
        return true;
    }

    static boolean isMultipleSelect(String questionType) {
        return "MultipleSelect".equalsIgnoreCase(questionType);
    }

    /** Trim, collapse internal whitespace, lower-case. */
    public static String normalize(String value) {
        return String.join(" ", value.trim().split("\\s+")).trim().toLowerCase(Locale.ROOT);
    }
}
