package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import org.springframework.stereotype.Service;

/** Local demo identities only. Replace the token parser when the shared login is agreed. */
@Service
public class TeacherCourseAccess {
    private final TeachingClassRepository classes;

    public TeacherCourseAccess(TeachingClassRepository classes) {
        this.classes = classes;
    }

    public Long teacherId(String authorization) {
        if (authorization == null || !authorization.matches("Bearer user-[0-9]{1,18}")) {
            throw new BusinessException(401, "请先登录教师账号");
        }
        return Long.valueOf(authorization.substring("Bearer user-".length()));
    }

    public Long requireTeacher(String authorization, Long courseId) {
        Long teacherId = teacherId(authorization);
        if (courseId == null) throw new BusinessException(400, "请指定课程");
        classes.findById(courseId).filter(c -> !c.getDeleted() && teacherId.equals(c.getTeacherId()))
                .orElseThrow(() -> new BusinessException(403, "无权操作此课程"));
        return teacherId;
    }
}
