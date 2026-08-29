package com.ielts.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;
import org.springframework.data.domain.Persistable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "questions", schema = "catalog")
public class Question implements Persistable<UUID> {

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "question_group_id", nullable = false, insertable = false, updatable = false)
    private UUID questionGroupId;

    @Column(name = "number", nullable = false)
    private int number;

    @Column(name = "type", nullable = false, length = 32)
    private QuestionType type;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "definition_json", nullable = false)
    private String definitionJson = "{}";

    /**
     * Server-only. This never reaches a candidate snapshot, a score report or the
     * post-submission review, which shows only whether an answer was right.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "answer_key_json", nullable = false)
    private String answerKeyJson = "{}";

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_group_id", nullable = false)
    private QuestionGroup questionGroup;

    protected Question() {
    }

    public Question(
            UUID id,
            QuestionGroup questionGroup,
            int number,
            QuestionType type,
            String definitionJson,
            String answerKeyJson,
            int displayOrder) {
        this.id = id;
        this.newRecord = true;
        this.questionGroup = questionGroup;
        this.questionGroupId = questionGroup.getId();
        this.number = number;
        this.type = type;
        this.definitionJson = definitionJson;
        this.answerKeyJson = answerKeyJson;
        this.displayOrder = displayOrder;
    }

    public UUID getId() {
        return id;
    }

    public UUID getQuestionGroupId() {
        return questionGroupId;
    }

    public int getNumber() {
        return number;
    }

    public QuestionType getType() {
        return type;
    }

    public String getDefinitionJson() {
        return definitionJson;
    }

    public String getAnswerKeyJson() {
        return answerKeyJson;
    }

    public int getDisplayOrder() {
        return displayOrder;
    }

    public QuestionGroup getQuestionGroup() {
        return questionGroup;
    }

    public void updateAnswerKey(String answerKeyJson) {
        this.answerKeyJson = answerKeyJson;
    }

    public void updateDefinition(String definitionJson) {
        this.definitionJson = definitionJson;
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
