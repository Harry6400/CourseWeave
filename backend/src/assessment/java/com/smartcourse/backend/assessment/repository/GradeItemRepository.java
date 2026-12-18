package com.smartcourse.backend.assessment.repository;

import com.smartcourse.backend.assessment.entity.GradeItem;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GradeItemRepository extends JpaRepository<GradeItem, Long> {
    List<GradeItem> findByClassIdAndStudentId(Long classId, Long studentId);

    List<GradeItem> findByStudentId(Long studentId);

    Optional<GradeItem> findByTaskIdAndStudentId(Long taskId, Long studentId);

    List<GradeItem> findByTaskId(Long taskId);
}
