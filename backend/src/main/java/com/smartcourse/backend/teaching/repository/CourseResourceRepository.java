package com.smartcourse.backend.teaching.repository;

import com.smartcourse.backend.entity.CourseResource;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourseResourceRepository extends JpaRepository<CourseResource, Long> {
    @org.springframework.data.jpa.repository.Query("""
            select r from CourseResource r where r.deleted = false and
              (r.classId in ?1 or r.id in ?2 or (r.classId is null and r.uploaderId = ?3))
            order by r.id desc
            """)
    List<CourseResource> accessibleCandidates(java.util.Set<Long> classIds, java.util.Set<Long> shared, Long userId);
    List<CourseResource> findByClassIdAndDeletedFalse(Long classId);
}
