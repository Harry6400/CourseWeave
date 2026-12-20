package com.smartcourse.backend.teaching.repository;

import com.smartcourse.backend.entity.TeachingClass;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeachingClassRepository extends JpaRepository<TeachingClass, Long> {
    // 课程目录、资源与图谱都使用该课程中最早建立的教学班 ID。
    @org.springframework.data.jpa.repository.Query("""
            select c from TeachingClass c
            where c.teacherId = ?1 and c.deleted = false order by c.id
            """)
    List<TeachingClass> findByTeacherIdAndDeletedFalse(Long teacherId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from TeachingClass c where c.id = ?1 and c.teacherId = ?2 and c.deleted = false")
    Optional<TeachingClass> lockOwnedClass(Long id, Long teacherId);

    Optional<TeachingClass> findByInviteCodeAndDeletedFalse(String inviteCode);
}
