package com.studyflow.model;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * One subject row from a student's Anna University result sheet.
 * Owner = the account that saved it; a student only ever sees their own rows.
 * Grade already combines internal + exam marks, so no marks are stored here.
 */
@Entity
@Table(name = "result_entries",
        uniqueConstraints = @UniqueConstraint(name = "uq_result_owner_sem_code",
                columnNames = {"owner_id", "semester", "subject_code"}),
        indexes = @Index(name = "idx_result_owner", columnList = "owner_id"))
public class ResultEntry {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private int semester;

    @Column(name = "subject_code", nullable = false, length = 20)
    private String subjectCode;

    @Column(name = "subject_name", length = 120)
    private String subjectName;

    /** O, A+, A, B+, B, C, U or RA. */
    @Column(nullable = false, length = 4)
    private String grade;

    /** PASS or FAIL, derived from the grade on the server. */
    @Column(nullable = false, length = 8)
    private String result;

    @Column(nullable = false)
    private double credits;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_result_owner"))
    private Student owner;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Long getId() { return id; }
    public int getSemester() { return semester; }
    public void setSemester(int semester) { this.semester = semester; }
    public String getSubjectCode() { return subjectCode; }
    public void setSubjectCode(String subjectCode) { this.subjectCode = subjectCode; }
    public String getSubjectName() { return subjectName; }
    public void setSubjectName(String subjectName) { this.subjectName = subjectName; }
    public String getGrade() { return grade; }
    public void setGrade(String grade) { this.grade = grade; }
    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }
    public double getCredits() { return credits; }
    public void setCredits(double credits) { this.credits = credits; }
    public Student getOwner() { return owner; }
    public void setOwner(Student owner) { this.owner = owner; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
