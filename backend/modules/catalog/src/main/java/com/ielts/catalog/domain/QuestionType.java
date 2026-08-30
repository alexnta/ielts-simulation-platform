package com.ielts.catalog.domain;

/**
 * The persisted question kinds. These are the storage shapes, fewer than the ten
 * question types a source file may declare: several of those import into the same
 * storage kind and are told apart by the group's content.
 */
public enum QuestionType {

    MULTIPLE_CHOICE("MultipleChoice"),
    TRUE_FALSE_NOT_GIVEN("TrueFalseNotGiven"),
    MATCHING("Matching"),
    GAP_FILL("GapFill"),
    ESSAY("Essay"),
    MULTIPLE_SELECT("MultipleSelect"),
    YES_NO_NOT_GIVEN("YesNoNotGiven"),
    TABLE_COMPLETION("TableCompletion"),
    MATCHING_HEADINGS("MatchingHeadings"),
    /**
     * A question an examiner asks aloud. It carries no accepted answers, so the
     * grader already treats it as pending-manual and leaves it out of the
     * objective count, and nothing queues it for marking.
     */
    SPEAKING_PROMPT("SpeakingPrompt");

    private final String displayName;

    QuestionType(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static QuestionType fromDisplayName(String value) {
        for (QuestionType type : values()) {
            if (type.displayName.equals(value)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown question type: " + value);
    }
}
