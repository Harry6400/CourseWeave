package com.smartcourse.backend.assessment.repository;

import com.smartcourse.backend.assessment.entity.ExamAttempt;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExamAttemptRepository extends JpaRepository<ExamAttempt, Long> {
    Optional<ExamAttempt> findByTaskIdAndStudentId(Long taskId, Long studentId);

    List<ExamAttempt> findByTaskIdOrderBySubmittedAtDesc(Long taskId);

    List<ExamAttempt> findByStudentId(Long studentId);
}
