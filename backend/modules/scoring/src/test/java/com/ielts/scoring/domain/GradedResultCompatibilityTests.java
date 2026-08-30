package com.ielts.scoring.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.ielts.contracts.PlatformJson;
import com.ielts.contracts.ScoringContractVersions;
import com.ielts.contracts.ScoringContracts.GradedAttemptResultV1;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * What has to stay true for an optional field to be safe to add to a result that
 * is already stored in two tables and already travelling as an event.
 *
 * <p>Adding it is only compatible if both directions hold: a document written
 * before the field existed still reads, and a document carrying it still reads
 * for anything that does not know about it — a rollback, or a second instance
 * still running the previous build. Neither is worth assuming, so both are
 * asserted here rather than taken from Jackson's documented defaults.
 */
class GradedResultCompatibilityTests {

    /** A result exactly as it was stored before the field existed. */
    private static final String STORED_BEFORE_THE_FIELD = """
            {
              "schemaVersion": 1,
              "attemptId": "11111111-1111-1111-1111-111111111111",
              "examId": "22222222-2222-2222-2222-222222222222",
              "examVersionId": "33333333-3333-3333-3333-333333333333",
              "sectionType": "Reading",
              "contentHash": "abc",
              "correctCount": 28,
              "objectiveQuestionCount": 40,
              "answeredCount": 40,
              "band": 6.5,
              "bandConversionVersion": 1,
              "isBandProvisional": true,
              "gradedAtUtc": "2026-08-01T10:00:00+00:00",
              "questions": []
            }
            """;

    @Test
    @DisplayName("a result stored before the field reads back as not knowing, rather than as version zero")
    void readsAnOlderStoredResult() {
        GradedAttemptResultV1 result =
                PlatformJson.MAPPER.readValue(STORED_BEFORE_THE_FIELD, GradedAttemptResultV1.class);

        // Null, not 0. Those papers were marked before the rules were versioned,
        // and a default would claim they were marked under rules that did not exist.
        assertThat(result.answerEquivalenceVersion()).isNull();
        assertThat(result.correctCount()).isEqualTo(28);
        assertThat(result.band()).isEqualByComparingTo("6.5");
    }

    @Test
    @DisplayName("a result carrying a field this build does not know about still reads")
    void toleratesAnUnknownField() {
        // What a rollback, or an instance still on the previous build, would be
        // handed. If this threw, adding any field would be a breaking change.
        String withSomethingNewer = STORED_BEFORE_THE_FIELD
                .replace("\"isBandProvisional\": true,",
                        "\"isBandProvisional\": true, \"somethingAddedLater\": 7,");

        GradedAttemptResultV1 result =
                PlatformJson.MAPPER.readValue(withSomethingNewer, GradedAttemptResultV1.class);

        assertThat(result.correctCount()).isEqualTo(28);
    }

    @Test
    @DisplayName("the schema version stays 1, because the consumer gate is an equality check")
    void keepsTheSchemaVersion() {
        // Report refuses anything that is not exactly this number. Bumping it would
        // dead-letter every graded event still unprocessed at deploy time, and those
        // candidates would never get a report — a real cost for no gain, since an
        // added optional field breaks nothing.
        GradedAttemptResultV1 result =
                PlatformJson.MAPPER.readValue(STORED_BEFORE_THE_FIELD, GradedAttemptResultV1.class);

        assertThat(result.schemaVersion()).isEqualTo(ScoringContractVersions.GRADED_ATTEMPT_V1);
        assertThat(ScoringContractVersions.GRADED_ATTEMPT_V1).isEqualTo(1);
    }

    @Test
    @DisplayName("a result graded now records which rules marked it")
    void recordsTheRulesThatMarkedIt() {
        GradedAttemptResultV1 graded = PlatformJson.MAPPER.readValue(
                PlatformJson.MAPPER.writeValueAsString(new GradedAttemptResultV1(
                        ScoringContractVersions.GRADED_ATTEMPT_V1,
                        java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), java.util.UUID.randomUUID(),
                        "Reading", "hash", 30, 40, 40, new java.math.BigDecimal("7.0"), 1, true,
                        AnswerEquivalence.VERSION, java.time.OffsetDateTime.now(), java.util.List.of())),
                GradedAttemptResultV1.class);

        assertThat(graded.answerEquivalenceVersion()).isEqualTo(AnswerEquivalence.VERSION);
    }
}
