package com.smartcourse.backend.teaching.repository;

import com.smartcourse.backend.teaching.entity.CourseVideo;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourseVideoRepository extends JpaRepository<CourseVideo, Long> {
    List<CourseVideo> findByClassIdAndDeletedFalseOrderBySortOrderAsc(Long classId);
}
