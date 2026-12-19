package com.smartcourse.backend.teaching.repository;

import com.smartcourse.backend.entity.CourseResource;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourseResourceRepository extends JpaRepository<CourseResource, Long>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<CourseResource> {
    List<CourseResource> findByClassIdInAndDeletedFalse(List<Long> classIds);
    @org.springframework.data.jpa.repository.Query("select f.classId from CourseResource f where f.id = ?1 and f.deleted = false")
    Long classForResource(Long resourceId);
    boolean existsByClassIdAndFileUrlAndDeletedFalse(Long classId, String fileUrl);
    List<CourseResource> findByClassIdAndDeletedFalse(Long classId);
}
