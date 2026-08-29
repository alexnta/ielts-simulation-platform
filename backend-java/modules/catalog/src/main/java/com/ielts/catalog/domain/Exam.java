package com.ielts.catalog.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "exams", schema = "catalog")
public class Exam {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "code", nullable = false, length = 100)
    private String code;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "type", nullable = false, length = 32)
    private ExamType type;

    @OneToMany(mappedBy = "exam", cascade = CascadeType.ALL)
    private List<ExamVersion> versions = new ArrayList<>();

    protected Exam() {
    }

    public Exam(UUID id, String code, String name, ExamType type) {
        this.id = id;
        this.code = code;
        this.name = name;
        this.type = type;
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
}
