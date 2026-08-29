package com.ielts.catalog.domain;

import java.util.Comparator;

/**
 * Display ordering for question groups. Group identity is a deterministic hash,
 * so ordering by id put groups in an arbitrary order and a candidate could see
 * questions 18-22 before 14-17. A group's place is decided by the questions it
 * holds.
 *
 * <p>Presentation only: the content hash deliberately keeps ordering by id, so
 * the hash of an already-published version never changes.
 */
public final class CatalogOrdering {

    public static final Comparator<QuestionGroup> BY_FIRST_QUESTION =
            Comparator.comparingInt(CatalogOrdering::groupOrder);

    private CatalogOrdering() {
    }

    public static int groupOrder(QuestionGroup group) {
        return group.getQuestions().stream()
                .mapToInt(Question::getDisplayOrder)
                .min()
                .orElse(Integer.MAX_VALUE);
    }
}
