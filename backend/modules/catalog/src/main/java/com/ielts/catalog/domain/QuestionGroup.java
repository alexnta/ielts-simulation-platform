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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "question_groups", schema = "catalog")
public class QuestionGroup implements Persistable<UUID> {

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "part_id", nullable = false, insertable = false, updatable = false)
    private UUID partId;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "instructions", nullable = false, length = 2000)
    private String instructions;

    /**
     * Held as the raw jsonb text rather than a parsed tree: the API hands it to
     * the client verbatim, and re-serialising it here would risk changing the
     * bytes that the content hash was taken over.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "content_json", nullable = false)
    private String contentJson = "{}";

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "part_id", nullable = false)
    private Part part;

    @OneToMany(mappedBy = "questionGroup", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Question> questions = new ArrayList<>();

    protected QuestionGroup() {
    }

    public QuestionGroup(UUID id, Part part, String title, String instructions, String contentJson) {
        this.id = id;
        this.newRecord = true;
        this.part = part;
        this.partId = part.getId();
        this.title = title;
        this.instructions = instructions;
        this.contentJson = contentJson;
    }

    public UUID getId() {
        return id;
    }

    public UUID getPartId() {
        return partId;
    }

    public String getTitle() {
        return title;
    }

    public String getInstructions() {
        return instructions;
    }

    public String getContentJson() {
        return contentJson;
    }

    public Part getPart() {
        return part;
    }

    public List<Question> getQuestions() {
        return questions;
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
