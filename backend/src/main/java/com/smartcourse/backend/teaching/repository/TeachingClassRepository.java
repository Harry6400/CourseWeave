package com.smartcourse.backend.teaching.repository;

import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.service.CourseMetadata;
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

    static String courseNameOf(TeachingClass item) {
        Object name = CourseMetadata.forDisplay(item).get("courseName");
        return name instanceof String title && !title.isBlank() ? title.strip() : item.getClassName().strip();
    }

    default Long courseIdOf(TeachingClass item) {
        String courseName = courseNameOf(item);
        return findByTeacherIdAndDeletedFalse(item.getTeacherId()).stream()
                .filter(tc -> !"IMPORTED".equals(tc.getClassType()))
                .filter(tc -> courseName.equals(courseNameOf(tc)))
                .map(TeachingClass::getId).findFirst().orElse(item.getId());
    }

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from TeachingClass c where c.id = ?1 and c.deleted = false")
    Optional<TeachingClass> lockForGraphImport(Long id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select u from User u where u.id = ?1 and u.deleted = false")
    Optional<com.smartcourse.backend.entity.User> lockCourseOwner(Long teacherId);

    Optional<TeachingClass> findByInviteCodeAndDeletedFalse(String inviteCode);
}
