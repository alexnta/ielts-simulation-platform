package com.ielts.catalog.infrastructure;

import com.ielts.catalog.domain.ExamVersion;
import com.ielts.catalog.domain.ExamVersionStatus;
import com.ielts.contracts.CatalogAccess;
import com.ielts.contracts.ClassActor;
import com.ielts.contracts.ClassroomAccess;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Catalog-owned visibility gate used before content can be launched or assigned. */
@Service
public class CatalogAccessService implements CatalogAccess {

    private final ExamVersionRepository examVersions;
    private final ObjectProvider<ClassroomAccess> classroomAccess;

    public CatalogAccessService(ExamVersionRepository examVersions, ObjectProvider<ClassroomAccess> classroomAccess) {
        this.examVersions = examVersions;
        this.classroomAccess = classroomAccess;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean mayStart(UUID examId, UUID versionId, UUID candidateId) {
        if (examId == null || versionId == null) {
            return false;
        }
        ExamVersion version = examVersions.findByIdAndExamIdAndStatus(versionId, examId, ExamVersionStatus.PUBLISHED)
                .orElse(null);
        if (version == null) {
            return false;
        }
        if (version.getExam().isPublic()) {
            return true;
        }
        UUID classId = version.getExam().getOwningClassId();
        ClassroomAccess access = classroomAccess.getIfAvailable();
        return access != null && classId != null && candidateId != null
                && access.canView(classId, new ClassActor("Candidate", candidateId, false));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean mayAssign(UUID examId, UUID versionId, UUID classId, ClassActor actor) {
        if (examId == null || versionId == null || classId == null || actor == null) {
            return false;
        }
        ClassroomAccess access = classroomAccess.getIfAvailable();
        if (access == null || !access.canTeach(classId, actor)) {
            return false;
        }
        ExamVersion version = examVersions.findByIdAndExamIdAndStatus(versionId, examId, ExamVersionStatus.PUBLISHED)
                .orElse(null);
        if (version == null) {
            return false;
        }
        return version.getExam().isPublic() || version.getExam().belongsToClass(classId);
    }
}
