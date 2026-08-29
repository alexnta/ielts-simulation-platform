package com.ielts.catalog.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.List;

/**
 * The identity of an exam version's content. An attempt stores this hash, so it
 * can always be shown the material it was actually sat against, and a published
 * version is refused any change that would move it.
 *
 * <p>Ordering here is deliberately not the display ordering: groups are ordered
 * by id so that the hash of an already-published version never changes, even if
 * the way it is presented does.
 */
public final class CatalogContentHash {

    public static final int CONTENT_SCHEMA_VERSION = 1;

    private static final Comparator<Section> SECTION_ORDER =
            Comparator.comparingInt(Section::getDisplayOrder).thenComparing(Section::getId, DotNetGuidOrder.COMPARATOR);
    private static final Comparator<Part> PART_ORDER =
            Comparator.comparingInt(Part::getDisplayOrder).thenComparing(Part::getId, DotNetGuidOrder.COMPARATOR);
    private static final Comparator<QuestionGroup> GROUP_ORDER =
            Comparator.comparing(QuestionGroup::getId, DotNetGuidOrder.COMPARATOR);
    private static final Comparator<Question> QUESTION_ORDER =
            Comparator.comparingInt(Question::getDisplayOrder).thenComparing(Question::getId, DotNetGuidOrder.COMPARATOR);

    private CatalogContentHash() {
    }

    public static String compute(ExamVersion version) {
        return toUpperHex(sha256(buildContent(version)));
    }

    /** The exact string the hash is taken over. Public so it can be diffed against the .NET host's. */
    public static String buildContent(ExamVersion version) {
        StringBuilder content = new StringBuilder();
        content.append(version.getId()).append('|')
                .append(version.getExamId()).append('|')
                .append(version.getVersionNumber());

        for (Section section : sorted(version.getSections(), SECTION_ORDER)) {
            content.append('|').append(section.getId())
                    .append(':').append(section.getType().displayName())
                    .append(':').append(section.getDurationSeconds())
                    .append(':').append(section.getDisplayOrder());

            for (Part part : sorted(section.getParts(), PART_ORDER)) {
                content.append('|').append(part.getId())
                        .append(':').append(part.getNumber())
                        .append(':').append(part.getTitle())
                        .append(':').append(part.getDisplayOrder());

                for (QuestionGroup group : sorted(part.getQuestionGroups(), GROUP_ORDER)) {
                    content.append('|').append(group.getId())
                            .append(':').append(group.getTitle())
                            .append(':').append(group.getInstructions())
                            .append(':').append(JsonCanonicalizer.canonicalize(group.getContentJson()));

                    for (Question question : sorted(group.getQuestions(), QUESTION_ORDER)) {
                        content.append('|').append(question.getId())
                                .append(':').append(question.getNumber())
                                .append(':').append(question.getType().displayName())
                                .append(':').append(question.getDisplayOrder())
                                .append(':').append(JsonCanonicalizer.canonicalize(question.getDefinitionJson()))
                                .append(':').append(JsonCanonicalizer.canonicalize(question.getAnswerKeyJson()));
                    }
                }
            }
        }

        return content.toString();
    }

    private static <T> List<T> sorted(List<T> items, Comparator<T> order) {
        return items.stream().sorted(order).toList();
    }

    private static byte[] sha256(String content) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    private static String toUpperHex(byte[] bytes) {
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            hex.append(Character.forDigit((value >> 4) & 0xF, 16)).append(Character.forDigit(value & 0xF, 16));
        }
        return hex.toString().toUpperCase(java.util.Locale.ROOT);
    }
}
