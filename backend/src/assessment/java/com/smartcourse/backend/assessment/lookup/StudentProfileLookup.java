package com.smartcourse.backend.assessment.lookup;

import com.smartcourse.backend.entity.StudentProfile;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface StudentProfileLookup extends Repository<StudentProfile, Long> {
    Optional<StudentProfile> findByUserIdAndDeletedFalse(Long userId);
}
