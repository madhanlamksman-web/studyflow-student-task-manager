package com.studyflow.model;
import jakarta.persistence.*;
import java.time.Instant;
@Entity
@Table(name="ai_content_reports", indexes={@Index(name="idx_ai_report_status",columnList="status"),@Index(name="idx_ai_report_user",columnList="reported_by_id")})
public class AiContentReport {
 public enum Status { OPEN, RESOLVED }
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="reported_by_id",nullable=false) private Student reportedBy;
 @Column(nullable=false,length=40) private String reason;
 @Column(length=500) private String details;
 @Column(length=1000) private String question;
 @Column(nullable=false,length=4000) private String answer;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private Status status=Status.OPEN;
 @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt=Instant.now();
 public Long getId(){return id;} public Student getReportedBy(){return reportedBy;} public void setReportedBy(Student v){reportedBy=v;}
 public String getReason(){return reason;} public void setReason(String v){reason=v;}
 public String getDetails(){return details;} public void setDetails(String v){details=v;}
 public String getQuestion(){return question;} public void setQuestion(String v){question=v;}
 public String getAnswer(){return answer;} public void setAnswer(String v){answer=v;}
 public Status getStatus(){return status;} public void setStatus(Status v){status=v;}
 public Instant getCreatedAt(){return createdAt;}
}
