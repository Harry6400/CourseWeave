package com.smartcourse.backend.assessment.lookup;

import com.smartcourse.backend.entity.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface UserLookup extends Repository<User, Long> {
    Optional<User> findByIdAndDeletedFalse(Long id);
}
