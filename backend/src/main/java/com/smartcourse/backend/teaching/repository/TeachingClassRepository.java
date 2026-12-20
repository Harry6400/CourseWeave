package com.smartcourse.backend.teaching.repository;

import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.service.CourseMetadata;
import com.smartcourse.backend.teaching.service.PythonCourse;
import org.springframework.data.jpa.repository.Query;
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

    // Null denotes a standalone legacy class. Its display name is not a course identifier.
    static String explicitTitle(TeachingClass item) {
        Object name = CourseMetadata.forDisplay(item).get("courseName");
        return name instanceof String title && !title.isBlank() ? PythonCourse.normalize(title.strip()) : null;
    }

    static String courseNameOf(TeachingClass item) {
        String name = explicitTitle(item);
        return name != null ? name : item.getClassName().strip();
    }

    default Long courseIdOf(TeachingClass item) {
        String name = explicitTitle(item);
        if (name == null) return item.getId();
        return findByTeacherIdAndDeletedFalse(item.getTeacherId()).stream()
                .filter(tc -> !"IMPORTED".equals(tc.getClassType()))
                .filter(tc -> name.equals(explicitTitle(tc)))
                .map(TeachingClass::getId).findFirst().orElse(item.getId());
    }

    interface OwnedRoom {
        Long getTeacherId();
        TeachingClass getClassroom();
    }

    // The left join distinguishes a teacher without any classes from an invalid account.
    @Query("""
            select u.id as teacherId, t as classroom
            from User u left join TeachingClass t on t.teacherId = u.id and t.deleted = false
                and (t.classType is null or t.classType <> 'IMPORTED')
            where u.id = ?1 and u.deleted = false and u.userType = 'TEACHER' and u.status = 'ENABLED'
            order by t.id
            """)
    List<OwnedRoom> teacherRoster(Long teacherId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from TeachingClass c where c.id = ?1 and c.teacherId = ?2 and c.deleted = false")
    Optional<TeachingClass> lockOwnedClass(Long id, Long teacherId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select u from User u where u.id = ?1 and u.deleted = false")
    Optional<com.smartcourse.backend.entity.User> lockCourseOwner(Long teacherId);

    Optional<TeachingClass> findByInviteCodeAndDeletedFalse(String inviteCode);
}
