package com.ielts.contracts;

import com.ielts.contracts.CatalogExamSnapshot.PublishedExamSnapshot;
import java.util.Optional;
import java.util.UUID;

/** How Attempt reads published content without reaching into Catalog's tables. */
public interface CatalogExamSnapshotProvider {

    Optional<PublishedExamSnapshot> getPublishedExamSnapshot(UUID examId, UUID examVersionId);
}
