package com.ielts.scoring.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.ielts.contracts.CatalogAnswerKeyProvider.CatalogQuestionAnswerKeyV1;
import com.ielts.contracts.PlatformJson;
import com.ielts.contracts.ScoringContracts.AttemptSubmissionSnapshotV1;
import com.ielts.contracts.ScoringContracts.GradedQuestionOutcomeV1;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;

/** A "Choose TWO letters" question, whose one correct set is C and D. */
class MultipleSelectGradingTests {

    private static final OffsetDateTime GRADED_AT = OffsetDateTime.of(2026, 8, 29, 0, 0, 0, 0, ZoneOffset.UTC);
    private static final UUID QUESTION_ID = UUID.fromString("33333333-3333-3333-3333-333333333331");
    private static final String CHOOSE_TWO = "{\"schemaVersion\":1,\"acceptedAnswers\":[[\"C\",\"D\"]]}";

    private static GradedQuestionOutcomeV1 gradeSelection(String selectedJson, String keyJson) {
        Map<String, JsonNode> answers = new LinkedHashMap<>();
        if (selectedJson != null) {
            answers.put(QUESTION_ID.toString(), PlatformJson.MAPPER.readTree(selectedJson));
        }

        AttemptSubmissionSnapshotV1 submission = new AttemptSubmissionSnapshotV1(
                1, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "hash", "Reading",
                GRADED_AT, answers, Map.of(), 1);
        CatalogQuestionAnswerKeyV1 key =
                new CatalogQuestionAnswerKeyV1(QUESTION_ID, "Reading", 21, "MultipleSelect", keyJson);

        return ObjectiveGrader.grade(submission, List.of(key), BandConversionTable.V1, GRADED_AT)
                .questions()
                .get(0);
    }

    private static GradedQuestionOutcomeV1 gradeSelection(String selectedJson) {
        return gradeSelection(selectedJson, CHOOSE_TWO);
    }

    @Test
    @DisplayName("accepts the correct pair in either order")
    void acceptsTheCorrectPairInEitherOrder() {
        // "IN EITHER ORDER" on the answer sheet: a set, not a sequence.
        assertThat(gradeSelection("[\"C\",\"D\"]").outcome()).isEqualTo("Correct");
        assertThat(gradeSelection("[\"D\",\"C\"]").outcome()).isEqualTo("Correct");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "[\"C\",\"E\"]         | one wrong",
            "[\"A\",\"B\"]         | both wrong",
            "[\"C\"]               | too few",
            "[\"C\",\"D\",\"E\"]   | too many",
            "[\"C\",\"C\"]         | the same option twice"
    })
    @DisplayName("marks anything other than the exact set wrong")
    void marksAnythingOtherThanTheExactSetWrong(String selected, String why) {
        assertThat(gradeSelection(selected.trim()).outcome()).as(why).isEqualTo("Incorrect");
    }

    @Test
    @DisplayName("treats no selection as unanswered rather than wrong")
    void treatsNoSelectionAsUnanswered() {
        assertThat(gradeSelection("[]").outcome()).isEqualTo("Unanswered");
        assertThat(gradeSelection(null).outcome()).isEqualTo("Unanswered");
    }

    @Test
    @DisplayName("marks a single string wrong rather than failing")
    void marksASingleStringWrong() {
        assertThat(gradeSelection("\"C\"").outcome()).isEqualTo("Incorrect");
    }

    @Test
    @DisplayName("normalises selections the way it normalises every other answer")
    void normalisesSelections() {
        assertThat(gradeSelection("[\" c \",\"D\"]").outcome()).isEqualTo("Correct");
    }

    @Test
    @DisplayName("accepts a key that allows more than one combination")
    void acceptsMoreThanOneCombination() {
        String twoWays = "{\"schemaVersion\":1,\"acceptedAnswers\":[[\"A\",\"B\"],[\"C\",\"D\"]]}";
        assertThat(gradeSelection("[\"A\",\"B\"]", twoWays).outcome()).isEqualTo("Correct");
        assertThat(gradeSelection("[\"C\",\"D\"]", twoWays).outcome()).isEqualTo("Correct");
        assertThat(gradeSelection("[\"A\",\"D\"]", twoWays).outcome()).isEqualTo("Incorrect");
    }

    @Test
    @DisplayName("counts a multiple-select question as one objective question")
    void countsAsOneObjectiveQuestion() {
        Map<String, JsonNode> answers = new LinkedHashMap<>();
        answers.put(QUESTION_ID.toString(), PlatformJson.MAPPER.readTree("[\"C\",\"D\"]"));
        AttemptSubmissionSnapshotV1 submission = new AttemptSubmissionSnapshotV1(
                1, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "hash", "Reading",
                GRADED_AT, answers, Map.of(), 1);

        var graded = ObjectiveGrader.grade(
                submission,
                List.of(new CatalogQuestionAnswerKeyV1(QUESTION_ID, "Reading", 21, "MultipleSelect", CHOOSE_TWO)),
                BandConversionTable.V1,
                GRADED_AT);

        assertThat(graded.objectiveQuestionCount()).isEqualTo(1);
        assertThat(graded.correctCount()).isEqualTo(1);
        assertThat(graded.answeredCount()).isEqualTo(1);
    }
}
