package com.ielts.catalog.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "sections", schema = "catalog")
public class Section implements Persistable<UUID> {

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "exam_version_id", nullable = false, insertable = false, updatable = false)
    private UUID examVersionId;

    @Column(name = "type", nullable = false, length = 32)
    private ExamSectionType type;

    @Column(name = "duration_seconds", nullable = false)
    private int durationSeconds;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_version_id", nullable = false)
    private ExamVersion examVersion;

    @OneToMany(mappedBy = "section", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Part> parts = new ArrayList<>();

    protected Section() {
    }

    public Section(UUID id, ExamVersion examVersion, ExamSectionType type, int durationSeconds, int displayOrder) {
        this.id = id;
        this.newRecord = true;
        this.examVersion = examVersion;
        this.examVersionId = examVersion.getId();
        this.type = type;
        this.durationSeconds = durationSeconds;
        this.displayOrder = displayOrder;
    }

    public UUID getId() {
        return id;
    }

    public UUID getExamVersionId() {
        return examVersionId;
    }

    public ExamSectionType getType() {
        return type;
    }

    public int getDurationSeconds() {
        return durationSeconds;
    }

    public int getDisplayOrder() {
        return displayOrder;
    }

    public ExamVersion getExamVersion() {
        return examVersion;
    }

    public List<Part> getParts() {
        return parts;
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
