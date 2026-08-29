package com.ielts.scoring.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.ielts.contracts.CatalogAnswerKeyProvider.CatalogQuestionAnswerKeyV1;
import com.ielts.contracts.PlatformJson;
import com.ielts.contracts.ScoringContracts.AttemptSubmissionSnapshotV1;
import com.ielts.contracts.ScoringContracts.GradedAttemptResultV1;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;

class ObjectiveGraderTests {

    private static final OffsetDateTime GRADED_AT = OffsetDateTime.of(2026, 8, 29, 0, 0, 0, 0, ZoneOffset.UTC);

    private static CatalogQuestionAnswerKeyV1 key(int number, String type, String... accepted) {
        StringBuilder json = new StringBuilder("{\"schemaVersion\":1,\"acceptedAnswers\":[");
        for (int index = 0; index < accepted.length; index++) {
            if (index > 0) {
                json.append(',');
            }
            json.append('"').append(accepted[index]).append('"');
        }
        json.append("]}");
        return new CatalogQuestionAnswerKeyV1(
                UUID.nameUUIDFromBytes(("q" + number).getBytes()), "Reading", number, type, json.toString());
    }

    private static GradedAttemptResultV1 grade(List<CatalogQuestionAnswerKeyV1> keys, Map<Integer, String> answers) {
        Map<String, JsonNode> byQuestion = new LinkedHashMap<>();
        keys.forEach(k -> {
            String answer = answers.get(k.number());
            if (answer != null) {
                byQuestion.put(k.questionId().toString(), PlatformJson.MAPPER.readTree("\"" + answer + "\""));
            }
        });

        AttemptSubmissionSnapshotV1 submission = new AttemptSubmissionSnapshotV1(
                1, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "hash", "Reading",
                GRADED_AT, byQuestion, Map.of(), 1);
        return ObjectiveGrader.grade(submission, keys, BandConversionTable.V1, GRADED_AT);
    }

    @ParameterizedTest
    @CsvSource({
            "'  TRUE  ', TRUE",
            "true, TRUE",
            "'the   answer', the answer",
            "THE ANSWER, 'the  answer'"
    })
    @DisplayName("forgives spacing and case, the way a paper marker would")
    void forgivesSpacingAndCase(String submitted, String accepted) {
        var graded = grade(List.of(key(1, "TrueFalseNotGiven", accepted)), Map.of(1, submitted));
        assertThat(graded.questions().get(0).outcome()).isEqualTo("Correct");
    }

    @Test
    @DisplayName("does not forgive a misspelling")
    void doesNotForgiveMisspelling() {
        var graded = grade(List.of(key(1, "GapFill", "September")), Map.of(1, "Septmber"));
        assertThat(graded.questions().get(0).outcome()).isEqualTo("Incorrect");
    }

    @Test
    @DisplayName("accepts any listed alternative")
    void acceptsAnyListedAlternative() {
        var keys = List.of(key(1, "GapFill", "water", "sea water"));
        assertThat(grade(keys, Map.of(1, "sea water")).questions().get(0).outcome()).isEqualTo("Correct");
        assertThat(grade(keys, Map.of(1, "water")).questions().get(0).outcome()).isEqualTo("Correct");
    }

    @Test
    @DisplayName("leaves an essay out of the objective count entirely")
    void leavesAnEssayOutOfTheObjectiveCount() {
        CatalogQuestionAnswerKeyV1 essay = new CatalogQuestionAnswerKeyV1(
                UUID.randomUUID(), "Reading", 2, "Essay", "{\"schemaVersion\":1,\"evaluation\":\"manual\"}");
        List<CatalogQuestionAnswerKeyV1> keys = new ArrayList<>(List.of(key(1, "GapFill", "yes")));
        keys.add(essay);

        var graded = grade(keys, Map.of(1, "yes"));

        assertThat(graded.objectiveQuestionCount()).isEqualTo(1);
        assertThat(graded.correctCount()).isEqualTo(1);
        assertThat(graded.questions()).hasSize(2);
        assertThat(graded.questions().get(1).outcome()).isEqualTo("PendingManual");
    }

    @Test
    @DisplayName("ignores keys belonging to another section")
    void ignoresOtherSections() {
        CatalogQuestionAnswerKeyV1 listening = new CatalogQuestionAnswerKeyV1(
                UUID.randomUUID(), "Listening", 1, "GapFill", "{\"schemaVersion\":1,\"acceptedAnswers\":[\"x\"]}");
        List<CatalogQuestionAnswerKeyV1> keys = new ArrayList<>(List.of(key(1, "GapFill", "yes")));
        keys.add(listening);

        assertThat(grade(keys, Map.of(1, "yes")).questions()).hasSize(1);
    }

    @Test
    @DisplayName("reports no band when there is nothing objective to convert")
    void reportsNoBandWithoutObjectiveQuestions() {
        CatalogQuestionAnswerKeyV1 essay = new CatalogQuestionAnswerKeyV1(
                UUID.randomUUID(), "Reading", 1, "Essay", "{\"schemaVersion\":1,\"evaluation\":\"manual\"}");
        assertThat(grade(List.of(essay), Map.of()).band()).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "40, 9.0",   // everything right
            "39, 9.0",   // exactly on the 0.975 threshold
            "38, 8.5",   // just below it
            "37, 8.5",   // exactly on 0.925
            "30, 7.0",   // exactly on 0.750
            "23, 6.0",   // exactly on 0.575
            "20, 5.5",   // half right
            "1,  2.5",   // below every threshold, so the lowest band on the scale
            "0,  0"      // nothing right is not a band at all
    })
    @DisplayName("converts a raw score to the provisional band scale")
    void convertsRawScoreToBand(int correct, String expectedBand) {
        assertThat(BandConversionTable.V1.convert(correct, 40))
                .contains(new BigDecimal(expectedBand));
    }

    @Test
    @DisplayName("marks the conversion as provisional, because it is not the official scale")
    void marksConversionProvisional() {
        assertThat(BandConversionTable.V1.isProvisional()).isTrue();
        assertThat(BandConversionTable.V1.version()).isEqualTo(1);
    }
}
