package com.ielts.catalog.domain;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * What has to be true before an exam version can be released to candidates.
 * Publication is the last point at which content can be corrected: a published
 * version is immutable, because attempts reference it.
 */
public final class CatalogPublication {

    public static final int CONTENT_SCHEMA_VERSION = CatalogContentHash.CONTENT_SCHEMA_VERSION;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private CatalogPublication() {
    }

    public static void publish(ExamVersion version, OffsetDateTime publishedAt) {
        List<String> errors = validate(version);
        if (!errors.isEmpty()) {
            throw new CatalogValidationException(errors);
        }

        version.setContentHash(CatalogContentHash.compute(version));
        version.publish(publishedAt);
    }

    public static List<String> validate(ExamVersion version) {
        List<String> errors = new ArrayList<>();

        if (version.getVersionNumber() <= 0) {
            errors.add("Version number must be positive.");
        }

        if (version.getSections().isEmpty()) {
            errors.add("An exam version must contain at least one section.");
        }

        addDuplicateErrors(version.getSections(), section -> section.getType().displayName(), "section type", errors);
        addDuplicateErrors(version.getSections(), Section::getDisplayOrder, "section display order", errors);

        for (Section section : version.getSections()) {
            String sectionPath = "Section " + section.getType().displayName();
            if (section.getDurationSeconds() <= 0) {
                errors.add(sectionPath + " duration must be positive.");
            }

            if (section.getParts().isEmpty()) {
                errors.add(sectionPath + " must contain at least one part.");
            }

            addDuplicateErrors(section.getParts(), Part::getNumber, sectionPath + " part number", errors);
            addDuplicateErrors(section.getParts(), Part::getDisplayOrder, sectionPath + " part display order", errors);

            for (Part part : section.getParts()) {
                String partPath = sectionPath + ", part " + part.getNumber();
                if (part.getTitle() == null || part.getTitle().isBlank()) {
                    errors.add(partPath + " title is required.");
                }

                if (part.getQuestionGroups().isEmpty()) {
                    errors.add(partPath + " must contain at least one question group.");
                }

                for (QuestionGroup group : part.getQuestionGroups()) {
                    String groupPath = partPath + ", group " + group.getId();
                    validateGroupContent(group.getContentJson(), section.getType(), groupPath, errors);
                    addDuplicateErrors(group.getQuestions(), Question::getNumber, groupPath + " question number", errors);
                    addDuplicateErrors(group.getQuestions(), Question::getDisplayOrder,
                            groupPath + " question display order", errors);

                    if (group.getQuestions().isEmpty()) {
                        errors.add(groupPath + " must contain at least one question.");
                    }

                    for (Question question : group.getQuestions()) {
                        validateQuestion(question, groupPath + ", question " + question.getNumber(), errors);
                    }
                }
            }
        }

        return errors;
    }

    private static void validateGroupContent(
            String json,
            ExamSectionType sectionType,
            String path,
            List<String> errors) {
        JsonNode root = parseObject(json, path, errors);
        if (root == null) {
            return;
        }

        validateSchemaVersion(root, path, errors);
        String expectedKind = switch (sectionType) {
            case LISTENING -> "audio";
            case READING -> "passage";
            case SPEAKING -> "speaking";
            case WRITING -> "writing";
        };
        requireString(root, "kind", path, errors, expectedKind);
        validateOptionalImage(root, path, errors);

        switch (expectedKind) {
            case "passage" -> requireNonEmptyArray(root, "blocks", path, errors);
            case "audio" -> requireObject(root, "media", path, errors);
            case "writing" -> requireString(root, "taskLabel", path, errors, null);
            // A speaking part carries only which stage of the interview it is.
            // There is nothing to read, hear or fill in, so nothing more to require.
            case "speaking" -> requirePositiveInt(root, "stage", path, errors);
            default -> {
            }
        }
    }

    private static void validateQuestion(Question question, String path, List<String> errors) {
        if (question.getNumber() <= 0) {
            errors.add(path + " number must be positive.");
        }

        JsonNode definition = parseObject(question.getDefinitionJson(), path + " definition", errors);
        if (definition == null) {
            return;
        }

        validateSchemaVersion(definition, path + " definition", errors);
        requireString(definition, "prompt", path + " definition", errors, null);
        validateOptionalImage(definition, path + " definition", errors);

        QuestionType type = question.getType();
        if (type == QuestionType.MULTIPLE_CHOICE || type == QuestionType.MULTIPLE_SELECT
                || type == QuestionType.MATCHING || type == QuestionType.MATCHING_HEADINGS) {
            requireNonEmptyArray(definition, "options", path + " definition", errors);
        }

        if (type == QuestionType.GAP_FILL || type == QuestionType.TABLE_COMPLETION) {
            requireString(definition, "blankId", path + " definition", errors, null);
        }

        JsonNode answerKey = parseObject(question.getAnswerKeyJson(), path + " answer key", errors);
        if (answerKey == null) {
            return;
        }

        validateSchemaVersion(answerKey, path + " answer key", errors);
        // An essay is marked by a person and a speaking prompt is not marked at
        // all, so neither has anything to be marked against. Everything else
        // must: a question published without a key marks a right answer wrong.
        if (type != QuestionType.ESSAY && type != QuestionType.SPEAKING_PROMPT) {
            requireNonEmptyArray(answerKey, "acceptedAnswers", path + " answer key", errors);
        }
    }

    /**
     * An image is optional everywhere. When present it must be an object carrying
     * a non-empty url; alt text is required so a diagram never reaches a candidate
     * without a description.
     */
    private static void validateOptionalImage(JsonNode root, String path, List<String> errors) {
        JsonNode image = root.get("image");
        if (image == null) {
            return;
        }

        if (!image.isObject()) {
            errors.add(path + " image must be an object.");
            return;
        }

        requireString(image, "url", path + " image", errors, null);
        requireString(image, "alt", path + " image", errors, null);
    }

    private static JsonNode parseObject(String json, String path, List<String> errors) {
        try {
            JsonNode root = MAPPER.readTree(json);
            if (!root.isObject()) {
                errors.add(path + " must be a JSON object.");
                return null;
            }
            return root;
        } catch (JacksonException exception) {
            errors.add(path + " contains invalid JSON: " + exception.getOriginalMessage());
            return null;
        }
    }

    private static void validateSchemaVersion(JsonNode root, String path, List<String> errors) {
        JsonNode value = root.get("schemaVersion");
        if (value == null || !value.isIntegralNumber() || value.asInt() != CONTENT_SCHEMA_VERSION) {
            errors.add(path + " schemaVersion must be " + CONTENT_SCHEMA_VERSION + ".");
        }
    }

    private static void requireString(
            JsonNode root,
            String propertyName,
            String path,
            List<String> errors,
            String expectedValue) {
        JsonNode value = root.get(propertyName);
        if (value == null || !value.isString() || value.stringValue().isBlank()) {
            errors.add(path + " " + propertyName + " is required.");
            return;
        }

        if (expectedValue != null && !expectedValue.equals(value.stringValue())) {
            errors.add(path + " " + propertyName + " must be '" + expectedValue + "'.");
        }
    }

    private static void requireNonEmptyArray(JsonNode root, String propertyName, String path, List<String> errors) {
        JsonNode value = root.get(propertyName);
        if (value == null || !value.isArray() || value.isEmpty()) {
            errors.add(path + " " + propertyName + " must be a non-empty array.");
        }
    }

    private static void requirePositiveInt(JsonNode root, String propertyName, String path, List<String> errors) {
        JsonNode value = root.get(propertyName);
        if (value == null || !value.isIntegralNumber() || value.asInt() <= 0) {
            errors.add(path + " " + propertyName + " must be a positive whole number.");
        }
    }

    private static void requireObject(JsonNode root, String propertyName, String path, List<String> errors) {
        JsonNode value = root.get(propertyName);
        if (value == null || !value.isObject()) {
            errors.add(path + " " + propertyName + " must be an object.");
        }
    }

    private static <T, K> void addDuplicateErrors(
            Collection<T> items,
            Function<T, K> keySelector,
            String label,
            List<String> errors) {
        Map<K, Integer> counts = new LinkedHashMap<>();
        for (T item : items) {
            counts.merge(keySelector.apply(item), 1, Integer::sum);
        }

        counts.forEach((key, count) -> {
            if (count > 1) {
                errors.add("Duplicate " + label + ": " + key + ".");
            }
        });
    }
}
