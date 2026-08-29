package com.ielts.catalog.infrastructure;

import com.ielts.catalog.domain.ExamVersion;
import com.ielts.catalog.domain.ExamVersionStatus;
import com.ielts.contracts.CatalogAnswerKeyProvider;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hands answer keys to Scoring without either module reaching into the other's
 * tables. An unpublished version returns nothing at all rather than an empty
 * list, so a consumer can tell "not ready yet" from "nothing to mark" and retry.
 */
@Service
public class CatalogAnswerKeyService implements CatalogAnswerKeyProvider {

    private final ExamVersionRepository examVersions;

    public CatalogAnswerKeyService(ExamVersionRepository examVersions) {
        this.examVersions = examVersions;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<List<CatalogQuestionAnswerKeyV1>> getPublishedAnswerKeys(UUID examVersionId) {
        Optional<ExamVersion> version = examVersions.findById(examVersionId)
                .filter(item -> item.getStatus() == ExamVersionStatus.PUBLISHED);
        if (version.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(version.get().getSections().stream()
                .flatMap(section -> section.getParts().stream()
                        .flatMap(part -> part.getQuestionGroups().stream())
                        .flatMap(group -> group.getQuestions().stream())
                        .map(question -> new CatalogQuestionAnswerKeyV1(
                                question.getId(),
                                section.getType().displayName(),
                                question.getNumber(),
                                question.getType().displayName(),
                                question.getAnswerKeyJson())))
                .toList());
    }
}
