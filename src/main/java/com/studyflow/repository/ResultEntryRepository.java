package com.studyflow.repository;

import com.studyflow.model.ResultEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ResultEntryRepository extends JpaRepository<ResultEntry, Long> {
    List<ResultEntry> findByOwnerIdOrderBySemesterAscSubjectCodeAsc(Long ownerId);
    Optional<ResultEntry> findByOwnerIdAndSemesterAndSubjectCode(Long ownerId, int semester, String subjectCode);
    Optional<ResultEntry> findByIdAndOwnerId(Long id, Long ownerId);
}
