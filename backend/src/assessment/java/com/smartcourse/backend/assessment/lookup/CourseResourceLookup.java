package com.smartcourse.backend.assessment.lookup;

import com.smartcourse.backend.entity.CourseResource;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface CourseResourceLookup extends Repository<CourseResource, Long> {
    Optional<CourseResource> findById(Long id);
    List<CourseResource> findByClassIdAndDeletedFalse(Long classId);
}
