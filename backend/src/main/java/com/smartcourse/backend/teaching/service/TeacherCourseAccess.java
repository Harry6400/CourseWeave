package com.smartcourse.backend.teaching.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.entity.TeachingClass;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import org.springframework.stereotype.Service;

/** Local demo identities only. Replace the token parser when the shared login is agreed. */
@Service
public class TeacherCourseAccess {
    private final TeachingClassRepository classes;
    private final UserRepository users;

    public TeacherCourseAccess(TeachingClassRepository classes, UserRepository users) {
        this.classes = classes;
        this.users = users;
    }

    public Long teacherId(String authorization) {
        return requireRole(users, authorization, "TEACHER");
    }

    static Long requireRole(UserRepository users, String authorization, String role) {
        Long id = userId(authorization);
        users.findByIdAndDeletedFalse(id)
                .filter(user -> role.equals(user.getUserType()) && "ENABLED".equals(user.getStatus()))
                .orElseThrow(() -> new BusinessException(403,
                        "TEACHER".equals(role) ? "请使用有效的教师账号" : "当前账号不可执行此操作"));
        return id;
    }

    static List<TeachingClass> visibleClasses(TeachingClassRepository classes, String authorization) {
        var rooms = classes.teacherRoster(userId(authorization));
        if (rooms.isEmpty()) throw new BusinessException(403, "请使用有效的教师账号");
        return rooms.stream().map(TeachingClassRepository.OwnedRoom::getClassroom)
                .filter(java.util.Objects::nonNull).toList();
    }

    /** Resolve role, active account and course ownership together on read paths. */
    public List<Course> visibleCourses(String authorization) {
        return group(visibleClasses(classes, authorization));
    }

    public static Long userId(String authorization) {
        if (authorization == null || !authorization.matches("Bearer user-[1-9][0-9]{0,17}")) {
            throw new BusinessException(401, "请先登录教师账号");
        }
        return Long.valueOf(authorization.substring("Bearer user-".length()));
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    // Compatibility with the existing course catalogue. Never group unrelated rows by a missing title.
    public record Course(String name, List<TeachingClass> members) {
        public TeachingClass anchor() { return members.get(0); }
        public Long id() { return anchor().getId(); }
        public void requireChapter(Long id) {
            if (id == null) return;
            var info = anchor().getCourseInfoJson();
            try {
                if (info != null && id > 0) {
                    for (var item : JSON.readTree(info).path("catalogNodes"))
                        if (item.path("id").asLong(-1) == id) return;
                }
            } catch (JsonProcessingException ignored) { /* unreadable chapter data */ }
            throw new BusinessException(409, "章节不属于当前课程或已被删除，请刷新目录");
        }
        public void requireOpen() {
            if (members.stream().noneMatch(c -> "OPEN".equals(c.getStatus()))) throw new BusinessException(409, "请先开放一个教学班");
        }
    }

    public static boolean pythonClass(TeachingClass row) {
        return !"IMPORTED".equals(row.getClassType()) && PythonCourse.TITLE.equals(TeachingClassRepository.explicitTitle(row));
    }

    public static List<Course> group(List<TeachingClass> orderedClasses) {
        record Key(String title, Long fallbackId) {}
        return orderedClasses.stream().filter(c -> !"IMPORTED".equals(c.getClassType()))
                .collect(Collectors.groupingBy(c -> {
                    String title = TeachingClassRepository.explicitTitle(c);
                    return title == null ? new Key(c.getClassName(), c.getId()) : new Key(title, null);
                }, LinkedHashMap::new, Collectors.toList()))
                .entrySet().stream().map(entry -> new Course(entry.getKey().title(), entry.getValue())).toList();
    }

    public List<Course> courses(Long teacherId) {
        return group(classes.findByTeacherIdAndDeletedFalse(teacherId));
    }

    public Course course(Long teacherId, Long courseId) {
        return select(courses(teacherId), courseId);
    }

    private Course select(List<Course> courses, Long courseId) {
        if (courseId == null) throw new BusinessException(400, "请指定课程");
        return courses.stream().filter(c -> courseId.equals(c.id())).findFirst()
                .orElseThrow(() -> new BusinessException(403, "无权操作此课程，请使用课程 ID 而非其他教学班 ID"));
    }

    public Course visibleCourse(String authorization, Long courseId) {
        return select(visibleCourses(authorization), courseId);
    }

    public Long requireTeacher(String authorization, Long courseId) {
        return visibleCourse(authorization, courseId).anchor().getTeacherId();
    }

    // Lock before loading editable nodes, for both manual changes and AI imports.
    public Course lockCourse(String authorization, Long courseId) {
        return lockCourse(authorization, courseId, courseId);
    }

    public Course lockCourse(String authorization, Long courseId, Long classId) {
        Long teacherId = teacherId(authorization);
        if (courseId == null) throw new BusinessException(400, "请指定课程");
        if (classId == null) throw new BusinessException(400, "请指定教学班");
        // The anchor is always the smallest ID. Always acquire locks in ascending order.
        if (classId < courseId) throw new BusinessException(403, "请选择本课程的教学班");
        classes.lockOwnedClass(courseId, teacherId)
                .orElseThrow(() -> new BusinessException(403, "无权操作此课程"));
        if (!courseId.equals(classId)) {
            classes.lockOwnedClass(classId, teacherId)
                    .orElseThrow(() -> new BusinessException(403, "请选择本课程的教学班"));
        }
        Course locked = course(teacherId, courseId);
        if (locked.members().stream().noneMatch(c -> classId.equals(c.getId()))) {
            throw new BusinessException(403, "请选择本课程的教学班");
        }
        return locked;
    }
}
