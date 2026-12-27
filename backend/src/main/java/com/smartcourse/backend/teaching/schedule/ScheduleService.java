package com.smartcourse.backend.teaching.schedule;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ScheduleService {
    @Schema(name = "TeachingScheduleLesson")
    public record Lesson(String date, String time, Long classId, Long chapterId, String room) {
        LocalDate validatedDate() {
            if (classId == null || classId <= 0) throw new BusinessException(400, "请指定教学班");
            if (chapterId == null || chapterId <= 0 || room == null
                    || room.length() > 40 || room.chars().anyMatch(Character::isISOControl))
                throw new BusinessException(400, "请指定章节，教室最多填写 40 个字符");
            if (time == null || !time.matches("([01][0-9]|2[0-3]):[0-5][0-9]")
                    || date == null || !date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") || date.startsWith("0"))
                throw new BusinessException(400, "请填写有效的日期和开始时间");
            try {
                return LocalDate.parse(date);
            } catch (DateTimeParseException invalid) {
                throw new BusinessException(400, "课次日期不存在");
            }
        }
    }

    @Schema(name = "TeachingScheduleSnapshot")
    public record Snapshot(long version, List<Lesson> lessons) {}

    static final Comparator<Lesson> ORDER = Comparator.comparing(Lesson::date)
            .thenComparing(Lesson::time).thenComparing(Lesson::classId);

    private final TeacherCourseAccess access;
    private final EntityManager em;

    public ScheduleService(TeacherCourseAccess access, EntityManager em) {
        this.access = access;
        this.em = em;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot read(String auth, Long courseId) {
        Long teacherId = access.teacherId(auth);
        var courses = courseId == null ? access.courses(teacherId) : List.of(access.course(teacherId, courseId));
        var agenda = em.find(TeacherAgenda.class, teacherId);
        if (agenda == null) return new Snapshot(0, List.of());
        Set<Long> ids = courses.stream().flatMap(c -> c.members().stream())
                .map(TeachingClass::getId).collect(Collectors.toSet());
        return new Snapshot(agenda.version(), visible(agenda.lessons(), ids));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Lesson> courseLessons(String auth, Long courseId) {
        if (courseId == null) throw new BusinessException(400, "请指定课程");
        return read(auth, courseId).lessons();
    }

    static List<Lesson> visible(List<Lesson> lessons, Set<Long> ids) {
        return lessons.stream().filter(l -> ids.contains(l.classId())).sorted(ORDER).toList();
    }
}
