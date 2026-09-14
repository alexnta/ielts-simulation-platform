package com.ielts.contracts;

import java.util.UUID;

/** Catalog-owned publication and audience check before creating a new sitting or assignment. */
public interface CatalogAccess {
    boolean mayStart(UUID examId, UUID versionId, UUID candidateId);
    boolean mayAssign(UUID examId, UUID versionId, UUID classId, ClassActor actor);
}
