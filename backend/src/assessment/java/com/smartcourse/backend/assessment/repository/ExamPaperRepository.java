package com.smartcourse.backend.assessment.repository;

import com.smartcourse.backend.assessment.entity.ExamPaper;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExamPaperRepository extends JpaRepository<ExamPaper, Long> {
    List<ExamPaper> findByClassIdAndDeletedFalse(Long classId);
    java.util.Optional<ExamPaper> findFirstByClassIdAndDeletedFalseOrderByCreatedAtDesc(Long classId);
}
