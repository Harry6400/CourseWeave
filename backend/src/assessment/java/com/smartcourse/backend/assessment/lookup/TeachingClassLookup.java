package com.smartcourse.backend.assessment.lookup;

import com.smartcourse.backend.entity.TeachingClass;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface TeachingClassLookup extends Repository<TeachingClass, Long> {
    Optional<TeachingClass> findById(Long id);
    @org.springframework.data.jpa.repository.Query("select c from TeachingClass c where c.teacherId = ?1 and c.deleted = false order by c.id")
    List<TeachingClass> findByTeacherIdAndDeletedFalse(Long teacherId);
}
