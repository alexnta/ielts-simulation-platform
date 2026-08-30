package com.ielts.catalog.infrastructure;

import com.ielts.catalog.domain.Exam;
import com.ielts.contracts.CatalogExamDirectory;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Catalog answering the cheap half of what it knows: an exam's label. */
@Service
public class CatalogExamDirectoryService implements CatalogExamDirectory {

    private final ExamRepository exams;

    public CatalogExamDirectoryService(ExamRepository exams) {
        this.exams = exams;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, ExamSummary> examsById(Collection<UUID> examIds) {
        if (examIds == null || examIds.isEmpty()) {
            return Map.of();
        }

        Map<UUID, ExamSummary> byId = new HashMap<>();
        for (Exam exam : exams.findAllById(examIds)) {
            byId.put(exam.getId(), new ExamSummary(exam.getId(), exam.getCode(), exam.getName()));
        }
        return byId;
    }
}
