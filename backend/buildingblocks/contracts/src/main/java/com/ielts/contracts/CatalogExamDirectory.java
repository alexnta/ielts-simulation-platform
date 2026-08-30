package com.ielts.contracts;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * An exam's code and name, without its content.
 *
 * <p>{@link CatalogExamSnapshotProvider} already answers this, but it answers it
 * by loading every passage, question and option of a published version. A queue
 * that lists papers from five exams would pull five whole exams into memory to
 * print five short labels, so this exists to ask the cheap question on its own.
 */
public interface CatalogExamDirectory {

    /** An exam's identity, as a listing shows it. */
    record ExamSummary(UUID examId, String code, String name) {
    }

    /** Unknown ids are absent from the result rather than mapped to a blank. */
    Map<UUID, ExamSummary> examsById(Collection<UUID> examIds);
}
