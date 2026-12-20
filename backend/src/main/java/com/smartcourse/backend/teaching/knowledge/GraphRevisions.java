package com.smartcourse.backend.teaching.knowledge;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Readers use a snapshot transaction. Writers lock the course before reading its revision. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class GraphRevisions {
    private final EntityManager em;
    private final TeacherCourseAccess access;

    public GraphRevisions(EntityManager em, TeacherCourseAccess access) {
        this.em = em;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public long current(Long courseId) {
        var row = em.find(GraphRevision.class, courseId);
        return row == null ? 0 : row.current();
    }

    public void check(Long courseId, Long expected) {
        if (expected == null || expected < 0) throw new BusinessException(400, "请指定图谱版本");
        if (current(courseId) != expected) throw new BusinessException(409, "图谱已更新，请刷新后重新核对知识点");
    }

    // A failed edit rolls back both the data and the increment. Old clients can omit expectedVersion.
    public TeacherCourseAccess.Course beginEdit(String auth, Long courseId, Long expectedVersion) {
        var course = access.lockCourse(auth, courseId);
        course.requireOpen();
        if (expectedVersion != null) check(courseId, expectedVersion);
        var row = em.find(GraphRevision.class, courseId);
        if (row == null) {
            row = new GraphRevision(courseId);
            em.persist(row);
        }
        row.advance();
        return course;
    }
}
