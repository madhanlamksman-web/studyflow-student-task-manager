package com.studyflow.repository;
import com.studyflow.model.AiContentReport;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface AiContentReportRepository extends JpaRepository<AiContentReport,Long> {
 List<AiContentReport> findAllByOrderByCreatedAtDesc();
}
