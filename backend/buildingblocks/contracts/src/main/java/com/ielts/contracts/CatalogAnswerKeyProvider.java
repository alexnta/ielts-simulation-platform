package com.ielts.contracts;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Answer keys for Scoring. Server-side only: this never travels over HTTP, and
 * nothing on the candidate side can reach it.
 */
public interface CatalogAnswerKeyProvider {

    record CatalogQuestionAnswerKeyV1(
            UUID questionId,
            String sectionType,
            int number,
            String type,
            String answerKeyJson) {
    }

    Optional<List<CatalogQuestionAnswerKeyV1>> getPublishedAnswerKeys(UUID examVersionId);
}
