package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import org.springframework.stereotype.Service;

@Service
public class RosterAccess {
    private final TeachingClassRepository classes;
    private final UserRepository users;

    public RosterAccess(TeachingClassRepository classes, UserRepository users) {
        this.classes = classes;
        this.users = users;
    }

    public Long requireTeacher(String authorization) {
        return requireRole(authorization, "TEACHER");
    }

    public Long requireRole(String authorization, String role) {
        Long id = TeacherCourseAccess.userId(authorization);
        users.findByIdAndDeletedFalse(id)
                .filter(user -> role.equals(user.getUserType()) && "ENABLED".equals(user.getStatus()))
                .orElseThrow(() -> new BusinessException(403, "当前账号不可执行此操作"));
        return id;
    }

    public TeachingClass ownedClass(Long teacherId, Long classId, boolean lock) {
        if (classId == null) throw new BusinessException(400, "请指定教学班");
        return (lock ? classes.lockForGraphImport(classId) : classes.findById(classId))
                .filter(tc -> !Boolean.TRUE.equals(tc.getDeleted()) && !"IMPORTED".equals(tc.getClassType()))
                .filter(tc -> teacherId.equals(tc.getTeacherId()))
                .orElseThrow(() -> new BusinessException(404, "班级不存在或无权操作"));
    }

    /** Lock the actual membership target, not its course anchor. Caller must be transactional. */
    public TeachingClass lockOpenClass(Long teacherId, Long classId) {
        var target = ownedClass(teacherId, classId, true);
        if (!"OPEN".equals(target.getStatus())) throw new BusinessException(409, "教学班已关闭，不能添加学生");
        return target;
    }
}
