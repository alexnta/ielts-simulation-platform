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
@Table(name = "parts", schema = "catalog")
public class Part implements Persistable<UUID> {

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "section_id", nullable = false, insertable = false, updatable = false)
    private UUID sectionId;

    @Column(name = "number", nullable = false)
    private int number;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "section_id", nullable = false)
    private Section section;

    @OneToMany(mappedBy = "part", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<QuestionGroup> questionGroups = new ArrayList<>();

    protected Part() {
    }

    public Part(UUID id, Section section, int number, String title, int displayOrder) {
        this.id = id;
        this.newRecord = true;
        this.section = section;
        this.sectionId = section.getId();
        this.number = number;
        this.title = title;
        this.displayOrder = displayOrder;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSectionId() {
        return sectionId;
    }

    public int getNumber() {
        return number;
    }

    public String getTitle() {
        return title;
    }

    public int getDisplayOrder() {
        return displayOrder;
    }

    public Section getSection() {
        return section;
    }

    public List<QuestionGroup> getQuestionGroups() {
        return questionGroups;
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
