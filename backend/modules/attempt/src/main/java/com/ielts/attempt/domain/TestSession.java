package com.ielts.attempt.domain;

import com.ielts.contracts.PlatformJson;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;
import tools.jackson.core.type.TypeReference;

/**
 * An ordered run of section attempts — Listening, then Reading, then Writing —
 * taken back to back as one sitting.
 *
 * <p>A session owns no timer and no answers. Each section stays an ordinary
 * attempt with its own server-authoritative deadline and submission, so full-test
 * mode adds sequencing without changing how any one section behaves. The session
 * only records which section comes next.
 */
@Entity
@Table(name = "test_sessions", schema = "attempt")
public class TestSession implements Persistable<UUID> {

    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {
    };
    private static final TypeReference<List<UUID>> IDS = new TypeReference<>() {
    };

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "exam_id", nullable = false)
    private UUID examId;

    @Column(name = "exam_version_id", nullable = false)
    private UUID examVersionId;

    @Column(name = "candidate_name", length = 200)
    private String candidateName;

    /** The account sitting this session, when there is one. */
    @Column(name = "candidate_id")
    private UUID candidateId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "section_order_json", nullable = false)
    private String sectionOrderJson = "[]";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "attempt_ids_json", nullable = false)
    private String attemptIdsJson = "[]";

    @Column(name = "current_index", nullable = false)
    private int currentIndex;

    @Convert(converter = AttemptEnumConverters.TestSessionStatusConverter.class)
    @Column(name = "status", nullable = false, length = 32)
    private TestSessionStatus status;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "completed_at_utc")
    private OffsetDateTime completedAtUtc;

    protected TestSession() {
    }

    private TestSession(
            UUID id,
            UUID examId,
            UUID examVersionId,
            String candidateName,
            List<String> sectionOrder,
            OffsetDateTime createdAt) {
        this.id = id;
        this.newRecord = true;
        this.examId = examId;
        this.examVersionId = examVersionId;
        this.candidateName = candidateName;
        this.sectionOrderJson = PlatformJson.MAPPER.writeValueAsString(sectionOrder);
        this.attemptIdsJson = "[]";
        this.currentIndex = 0;
        this.status = TestSessionStatus.IN_PROGRESS;
        this.createdAt = createdAt;
    }

    public static TestSession create(
            UUID examId,
            UUID examVersionId,
            String candidateName,
            List<String> sectionOrder,
            OffsetDateTime createdAt) {
        if (sectionOrder == null || sectionOrder.isEmpty()) {
            throw new IllegalArgumentException(
                    "A test session needs at least one section. (Parameter 'sectionOrder')");
        }

        LinkedHashSet<String> distinct = new LinkedHashSet<>();
        for (String section : sectionOrder) {
            distinct.add(section.toLowerCase(Locale.ROOT));
        }
        if (distinct.size() != sectionOrder.size()) {
            throw new IllegalArgumentException(
                    "A section may appear only once in a session. (Parameter 'sectionOrder')");
        }

        return new TestSession(UUID.randomUUID(), examId, examVersionId, candidateName, sectionOrder, createdAt);
    }

    public List<String> getSectionOrder() {
        List<String> value = PlatformJson.MAPPER.readValue(sectionOrderJson, STRINGS);
        return value == null ? List.of() : value;
    }

    public List<UUID> getAttemptIds() {
        List<UUID> value = PlatformJson.MAPPER.readValue(attemptIdsJson, IDS);
        return value == null ? List.of() : value;
    }

    public String getCurrentSection() {
        List<String> order = getSectionOrder();
        return currentIndex < order.size() ? order.get(currentIndex) : null;
    }

    /** Records the attempt created for the current section. */
    public void attachAttempt(UUID attemptId) {
        List<UUID> ids = new ArrayList<>(getAttemptIds());
        if (ids.size() > currentIndex) {
            return;
        }

        ids.add(attemptId);
        this.attemptIdsJson = PlatformJson.MAPPER.writeValueAsString(ids);
    }

    /** Moves to the next section, completing the session after the last one. */
    public void advance(OffsetDateTime now) {
        if (status == TestSessionStatus.COMPLETED) {
            return;
        }

        this.currentIndex++;
        int sections = getSectionOrder().size();
        if (currentIndex >= sections) {
            this.currentIndex = sections;
            this.status = TestSessionStatus.COMPLETED;
            this.completedAtUtc = now;
        }
    }

    @Override
    public UUID getId() {
        return id;
    }

    public UUID getExamId() {
        return examId;
    }

    public UUID getExamVersionId() {
        return examVersionId;
    }

    public String getCandidateName() {
        return candidateName;
    }

    public UUID getCandidateId() {
        return candidateId;
    }

    public void attachToCandidate(UUID candidateId) {
        this.candidateId = candidateId;
    }

    public int getCurrentIndex() {
        return currentIndex;
    }

    public TestSessionStatus getStatus() {
        return status;
    }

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
