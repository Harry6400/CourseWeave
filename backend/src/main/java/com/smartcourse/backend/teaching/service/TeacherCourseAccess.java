package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import org.springframework.stereotype.Service;

/** Local demo identities only. Replace the token parser when the shared login is agreed. */
@Service
public class TeacherCourseAccess {
    private final TeachingClassRepository classes;
    private final RosterAccess roster;

    public TeacherCourseAccess(TeachingClassRepository classes, RosterAccess roster) {
        this.classes = classes;
        this.roster = roster;
    }

    public Long teacherId(String authorization) {
        return roster.requireTeacher(authorization);
    }

    public static Long userId(String authorization) {
        if (authorization == null || !authorization.matches("Bearer user-[1-9][0-9]{0,17}")) {
            throw new BusinessException(401, "请先登录教师账号");
        }
        return Long.valueOf(authorization.substring("Bearer user-".length()));
    }

    public Long requireTeacher(String authorization, Long courseId) {
        Long teacherId = teacherId(authorization);
        if (courseId == null) throw new BusinessException(400, "请指定课程");
        var owner = classes.findById(courseId)
                .filter(c -> !c.getDeleted() && teacherId.equals(c.getTeacherId()) && !"IMPORTED".equals(c.getClassType()))
                .orElseThrow(() -> new BusinessException(403, "无权操作此课程"));
        if (!courseId.equals(classes.courseIdOf(owner))) {
            throw new BusinessException(400, "请使用课程 ID，不能以其他教学班 ID 读写课程内容");
        }
        return teacherId;
    }
}
