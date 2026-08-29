package com.ielts.catalog.infrastructure;

import com.ielts.catalog.domain.CatalogOrdering;
import com.ielts.catalog.domain.ExamVersion;
import com.ielts.catalog.domain.ExamVersionStatus;
import com.ielts.catalog.domain.Part;
import com.ielts.catalog.domain.Question;
import com.ielts.catalog.domain.QuestionGroup;
import com.ielts.catalog.domain.Section;
import com.ielts.contracts.CatalogContractVersions;
import com.ielts.contracts.CatalogExamSnapshot.ExamPartSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.ExamQuestionGroupSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.ExamQuestionSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.ExamSectionSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.PublishedExamSnapshot;
import com.ielts.contracts.CatalogExamSnapshotProvider;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The content an attempt is created from. Same shape as the candidate view and
 * for the same reason: an answer key has no field to travel in.
 */
@Service
public class CatalogSnapshotService implements CatalogExamSnapshotProvider {

    private final ExamVersionRepository examVersions;

    public CatalogSnapshotService(ExamVersionRepository examVersions) {
        this.examVersions = examVersions;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PublishedExamSnapshot> getPublishedExamSnapshot(UUID examId, UUID examVersionId) {
        return examVersions
                .findByIdAndExamIdAndStatus(examVersionId, examId, ExamVersionStatus.PUBLISHED)
                .map(CatalogSnapshotService::toSnapshot);
    }

    private static PublishedExamSnapshot toSnapshot(ExamVersion version) {
        return new PublishedExamSnapshot(
                CatalogContractVersions.EXAM_SNAPSHOT_V1,
                version.getExam().getId(),
                version.getExam().getCode(),
                version.getExam().getName(),
                version.getId(),
                version.getVersionNumber(),
                version.getContentHash(),
                version.getSections().stream()
                        .sorted(Comparator.comparingInt(Section::getDisplayOrder))
                        .map(section -> new ExamSectionSnapshot(
                                section.getId(),
                                section.getType().displayName(),
                                section.getDurationSeconds(),
                                section.getDisplayOrder(),
                                section.getParts().stream()
                                        .sorted(Comparator.comparingInt(Part::getDisplayOrder))
                                        .map(CatalogSnapshotService::toPart)
                                        .toList()))
                        .toList());
    }

    private static ExamPartSnapshot toPart(Part part) {
        return new ExamPartSnapshot(
                part.getId(),
                part.getNumber(),
                part.getTitle(),
                part.getDisplayOrder(),
                part.getQuestionGroups().stream()
                        .sorted(CatalogOrdering.BY_FIRST_QUESTION)
                        .map(CatalogSnapshotService::toGroup)
                        .toList());
    }

    private static ExamQuestionGroupSnapshot toGroup(QuestionGroup group) {
        return new ExamQuestionGroupSnapshot(
                group.getId(),
                group.getTitle(),
                group.getInstructions(),
                group.getContentJson(),
                group.getQuestions().stream()
                        .sorted(Comparator.comparingInt(Question::getDisplayOrder))
                        .map(question -> new ExamQuestionSnapshot(
                                question.getId(),
                                question.getNumber(),
                                question.getType().displayName(),
                                question.getDefinitionJson(),
                                question.getDisplayOrder()))
                        .toList());
    }
}
