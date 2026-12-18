package com.smartcourse.backend.assessment.lookup;

import com.smartcourse.backend.entity.ClassStudent;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface ClassStudentLookup extends Repository<ClassStudent, Long> {
    List<ClassStudent> findByClassIdAndDeletedFalse(Long classId);
    Optional<ClassStudent> findByClassIdAndStudentIdAndDeletedFalse(Long classId, Long studentId);
}
