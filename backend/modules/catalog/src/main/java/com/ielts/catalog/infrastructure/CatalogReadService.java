package com.ielts.catalog.infrastructure;

import com.ielts.catalog.domain.CatalogOrdering;
import com.ielts.catalog.domain.ExamVersion;
import com.ielts.catalog.domain.ExamVisibility;
import com.ielts.catalog.domain.ExamVersionStatus;
import com.ielts.catalog.domain.Part;
import com.ielts.catalog.domain.Question;
import com.ielts.catalog.domain.QuestionGroup;
import com.ielts.catalog.domain.Section;
import com.ielts.catalog.infrastructure.CatalogViews.ExamSectionSummary;
import com.ielts.catalog.infrastructure.CatalogViews.ExamSummary;
import com.ielts.catalog.infrastructure.CatalogViews.ExamVersionDetails;
import com.ielts.catalog.infrastructure.CatalogViews.PartDetails;
import com.ielts.catalog.infrastructure.CatalogViews.QuestionDetails;
import com.ielts.catalog.infrastructure.CatalogViews.QuestionGroupDetails;
import com.ielts.catalog.infrastructure.CatalogViews.SectionDetails;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import com.ielts.contracts.ClassActor;
import com.ielts.contracts.ClassroomAccess;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CatalogReadService {

    private final ExamVersionRepository examVersions;
    private final ObjectProvider<ClassroomAccess> classroomAccess;

    public CatalogReadService(ExamVersionRepository examVersions, ObjectProvider<ClassroomAccess> classroomAccess) {
        this.examVersions = examVersions;
        this.classroomAccess = classroomAccess;
    }

    /**
     * One entry per exam: the highest published version of each, ordered by code.
     * An older published version stays readable by id — attempts reference it —
     * but it is not what a candidate is offered.
     */
    @Transactional(readOnly = true)
    public List<ExamSummary> getPublishedExams() {
        List<ExamSummary> published = examVersions.findByStatusAndExamVisibility(
                        ExamVersionStatus.PUBLISHED, ExamVisibility.PUBLIC).stream()
                .map(CatalogReadService::toSummary)
                .toList();

        return selectLatestPublishedVersions(published);
    }

    public static List<ExamSummary> selectLatestPublishedVersions(List<ExamSummary> publishedVersions) {
        Map<UUID, ExamSummary> latestByExam = new LinkedHashMap<>();
        for (ExamSummary version : publishedVersions) {
            latestByExam.merge(version.examId(), version,
                    (existing, candidate) -> candidate.versionNumber() > existing.versionNumber() ? candidate : existing);
        }

        return latestByExam.values().stream()
                // Ordinal comparison, so ordering does not shift with the server's locale.
                .sorted(Comparator.comparing(ExamSummary::code))
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<ExamVersionDetails> getPublishedVersion(UUID examId, UUID versionId, ClassActor actor) {
        return examVersions
                .findByIdAndExamIdAndStatus(versionId, examId, ExamVersionStatus.PUBLISHED)
                .filter(version -> mayReadPublished(version, actor))
                .map(CatalogReadService::toDetails);
    }

    private boolean mayReadPublished(ExamVersion version, ClassActor actor) {
        if (version.getExam().isPublic()) {
            return true;
        }
        UUID classId = version.getExam().getOwningClassId();
        ClassroomAccess access = classroomAccess.getIfAvailable();
        return access != null && classId != null && actor != null && access.canView(classId, actor);
    }

    private static ExamSummary toSummary(ExamVersion version) {
        return new ExamSummary(
                version.getExam().getId(),
                version.getExam().getCode(),
                version.getExam().getName(),
                version.getId(),
                version.getVersionNumber(),
                version.getExam().getVisibility().displayName(),
                version.getExam().getOwningClassId(),
                version.getExam().getPublicRequestState().displayName(),
                version.getPublishedAt(),
                version.getSections().stream()
                        .sorted(Comparator.comparingInt(Section::getDisplayOrder))
                        .map(section -> new ExamSectionSummary(
                                section.getType().displayName(),
                                section.getDurationSeconds(),
                                section.getParts().size(),
                                countQuestions(section)))
                        .toList());
    }

    private static int countQuestions(Section section) {
        return section.getParts().stream()
                .flatMap(part -> part.getQuestionGroups().stream())
                .mapToInt(group -> group.getQuestions().size())
                .sum();
    }

    private static ExamVersionDetails toDetails(ExamVersion version) {
        return new ExamVersionDetails(
                version.getExam().getId(),
                version.getExam().getCode(),
                version.getExam().getName(),
                version.getId(),
                version.getVersionNumber(),
                version.getExam().getVisibility().displayName(),
                version.getExam().getOwningClassId(),
                version.getExam().getPublicRequestState().displayName(),
                version.getContentHash(),
                version.getSections().stream()
                        .sorted(Comparator.comparingInt(Section::getDisplayOrder))
                        .map(CatalogReadService::toSectionDetails)
                        .toList());
    }

    private static SectionDetails toSectionDetails(Section section) {
        return new SectionDetails(
                section.getId(),
                section.getType().displayName(),
                section.getDurationSeconds(),
                section.getParts().stream()
                        .sorted(Comparator.comparingInt(Part::getDisplayOrder))
                        .map(CatalogReadService::toPartDetails)
                        .toList());
    }

    private static PartDetails toPartDetails(Part part) {
        return new PartDetails(
                part.getId(),
                part.getNumber(),
                part.getTitle(),
                part.getQuestionGroups().stream()
                        .sorted(CatalogOrdering.BY_FIRST_QUESTION)
                        .map(CatalogReadService::toQuestionGroupDetails)
                        .toList());
    }

    private static QuestionGroupDetails toQuestionGroupDetails(QuestionGroup group) {
        return new QuestionGroupDetails(
                group.getId(),
                group.getTitle(),
                group.getInstructions(),
                group.getContentJson(),
                group.getQuestions().stream()
                        .sorted(Comparator.comparingInt(Question::getDisplayOrder))
                        .map(question -> new QuestionDetails(
                                question.getId(),
                                question.getNumber(),
                                question.getType().displayName(),
                                question.getDefinitionJson(),
                                question.getDisplayOrder()))
                        .toList());
    }
}
