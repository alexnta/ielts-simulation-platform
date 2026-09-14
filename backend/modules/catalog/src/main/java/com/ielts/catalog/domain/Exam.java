package com.ielts.catalog.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "exams", schema = "catalog")
public class Exam implements Persistable<UUID> {

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "code", nullable = false, length = 100)
    private String code;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "type", nullable = false, length = 32)
    private ExamType type;

    @Column(name = "visibility", nullable = false, length = 32)
    private ExamVisibility visibility = ExamVisibility.PUBLIC;

    @Column(name = "owning_class_id")
    private UUID owningClassId;

    @Column(name = "public_request_state", nullable = false, length = 32)
    private PublicRequestState publicRequestState = PublicRequestState.APPROVED;

    @OneToMany(mappedBy = "exam", cascade = CascadeType.ALL)
    private List<ExamVersion> versions = new ArrayList<>();

    protected Exam() {
    }

    public Exam(UUID id, String code, String name, ExamType type) {
        this(id, code, name, type, ExamVisibility.PUBLIC, null, PublicRequestState.APPROVED);
    }

    public Exam(
            UUID id,
            String code,
            String name,
            ExamType type,
            ExamVisibility visibility,
            UUID owningClassId,
            PublicRequestState publicRequestState) {
        this.id = id;
        this.newRecord = true;
        this.code = code;
        this.name = name;
        this.type = type;
        this.visibility = visibility == null ? ExamVisibility.PUBLIC : visibility;
        this.owningClassId = owningClassId;
        this.publicRequestState = publicRequestState == null ? PublicRequestState.NOT_REQUESTED : publicRequestState;
        if (this.visibility == ExamVisibility.CLASS && this.owningClassId == null) {
            throw new IllegalArgumentException("A class-only exam must name its owning class.");
        }
    }

    /**
     * Renames the exam, and can move its code.
     *
     * <p>The code is not decoration. It is what a re-import matches on, so an
     * exam renamed to a code that a source file no longer uses will be imported
     * again as a new exam rather than as a new version of this one. That is the
     * whole risk and it is the caller's to accept: the alternative was a
     * catalogue where a paper's name and the order it appears in could never be
     * corrected after publication.
     *
     * <p>Versions are untouched. What was published stays exactly as published -
     * this changes the label on the folder, not the papers in it.
     */
    public void rename(String code, String name) {
        this.code = requireCode(code);
        this.name = requireName(name);
    }

    public static String requireCode(String code) {
        String trimmed = code == null ? "" : code.trim().toUpperCase(java.util.Locale.ROOT);
        if (trimmed.isEmpty() || trimmed.length() > 64) {
            throw new IllegalArgumentException("An exam code must be between 1 and 64 characters.");
        }
        return trimmed;
    }

    public static String requireName(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty() || trimmed.length() > 300) {
            throw new IllegalArgumentException("An exam name must be between 1 and 300 characters.");
        }
        return trimmed;
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public ExamType getType() {
        return type;
    }

    public List<ExamVersion> getVersions() {
        return versions;
    }

    public ExamVisibility getVisibility() {
        return visibility;
    }

    public UUID getOwningClassId() {
        return owningClassId;
    }

    public PublicRequestState getPublicRequestState() {
        return publicRequestState;
    }

    public boolean isPublic() {
        return visibility == ExamVisibility.PUBLIC;
    }

    public boolean belongsToClass(UUID classId) {
        return owningClassId != null && owningClassId.equals(classId);
    }

    public boolean isClassOnly() {
        return visibility == ExamVisibility.CLASS;
    }

    public void requestPublic() {
        if (visibility == ExamVisibility.PUBLIC) {
            publicRequestState = PublicRequestState.APPROVED;
            return;
        }
        publicRequestState = PublicRequestState.PENDING;
    }

    public void approvePublicRequest() {
        visibility = ExamVisibility.PUBLIC;
        publicRequestState = PublicRequestState.APPROVED;
    }

    public void rejectPublicRequest() {
        if (visibility == ExamVisibility.CLASS) {
            publicRequestState = PublicRequestState.REJECTED;
        }
    }

    /**
     * Ids are assigned by the importer, not generated, so Spring Data cannot tell
     * a new row from an existing one and would fall back to a merge — quietly
     * overwriting whatever already held that id. Saying so explicitly keeps the
     * insert an insert, and a colliding id fails loudly instead of stealing rows
     * from the exam that owns them.
     */
    @Override
    public boolean isNew() {
        return newRecord;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.newRecord = false;
    }
}
