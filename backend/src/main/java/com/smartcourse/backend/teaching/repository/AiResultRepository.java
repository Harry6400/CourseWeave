package com.smartcourse.backend.teaching.repository;

import com.smartcourse.backend.teaching.entity.AiResult;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiResultRepository extends JpaRepository<AiResult, Long> {
    List<AiResult> findByResultTypeAndStatus(String resultType, String status);
    java.util.Optional<AiResult> findFirstByClassIdAndTargetTypeAndTargetIdAndResultTypeAndStudentIdIsNullAndStatusOrderByIdDesc(
            Long courseId, String targetType, Long targetId, String type, String status);
}
