package com.smartcourse.backend.teaching.repository;

import com.smartcourse.backend.teaching.entity.CourseVideo;
import java.util.List;
import java.util.Collection;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourseVideoRepository extends JpaRepository<CourseVideo, Long> {
    @Query("""
            select distinct c.id from TeachingClass c, ClassStudent m
            where c.id = m.classId and m.studentId = ?1 and m.deleted = false and m.status = 'ACTIVE'
              and c.deleted = false and (c.classType is null or c.classType <> 'IMPORTED')
            """)
    List<Long> studentClasses(Long studentId);

    List<CourseVideo> findByClassIdInAndDeletedFalseOrderBySortOrderAscIdAsc(Collection<Long> classIds);

    List<CourseVideo> findByClassIdAndDeletedFalseOrderBySortOrderAsc(Long classId);
}
