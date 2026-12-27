package com.smartcourse.backend.teaching.material;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.CourseResource;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Authorize every binary read, including range requests. No material text is read from the database here. */
@Service
public class EditionReader {
    public record Original(Path path, String name, long version) {
        public String previewType() {
            String file = path.getFileName().toString();
            return switch (file.substring(file.lastIndexOf('.') + 1)) {
                case "pdf" -> "application/pdf";
                case "txt", "md", "py", "ipynb", "csv", "srt", "vtt" -> "text/plain;charset=UTF-8";
                case "png" -> "image/png";
                case "jpg", "jpeg" -> "image/jpeg";
                case "gif" -> "image/gif";
                case "webp" -> "image/webp";
                case "m4v", "mp4" -> "video/mp4";
                case "webm" -> "video/webm";
                case "ogv", "ogg" -> "video/ogg";
                case "mov" -> "video/quicktime";
                default -> throw new BusinessException(415, "该格式不支持原件内嵌预览");
            };
        }
    }

    private final EntityManager em;
    private final TeacherCourseAccess access;
    private final EditionFiles storage;

    public EditionReader(EntityManager em, TeacherCourseAccess access, EditionFiles storage) {
        this.em = em;
        this.access = access;
        this.storage = storage;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Original open(long viewer, long id, boolean download, Long expected) {
        var rows = em.createQuery("""
                select f, m.audience, coalesce(m.citationVersion, m.lockVersion), c.teacherId
                from CourseResource f, MaterialEdition m, TeachingClass c
                where f.id = :id and f.id = m.id and f.classId = m.courseId
                and m.courseId = c.id and c.deleted = false and c.teacherId = f.uploaderId
                and exists (select u.id from User u where u.id = c.teacherId and u.deleted = false
                    and u.userType = 'TEACHER' and u.status = 'ENABLED')
                and (f.deleted = false or m.retired = true or (m.retired is null and exists
                    (select e.id from MaterialEdition e where e.previousId = f.id and e.courseId = m.courseId)))
                """, Tuple.class).setParameter("id", id).getResultList();
        if (rows.size() != 1) throw missing();
        var row = rows.get(0);
        var file = row.get(0, CourseResource.class);
        long teacher = row.get(3, Long.class);
        Long version = row.get(2, Long.class);
        if (version == null || expected != null && !expected.equals(version)) throw missing();
        if (teacher != viewer) {
            if (!Boolean.FALSE.equals(file.getDeleted()) ||
                    !mayRead(viewer, teacher, file.getClassId(), row.get(1, String.class))) throw missing();
        }
        if (download && !Boolean.TRUE.equals(file.getDownloadEnabled()))
            throw new BusinessException(403, "该资料只允许预览");
        try {
            return new Original(storage.resolve(file), file.getFileName(), version);
        } catch (IOException ex) {
            throw missing();
        }
    }

    private boolean mayRead(long viewer, long teacher, long course, String audience) {
        if (audience == null || EditionService.DRAFT.equals(audience)) return false;
        var groups = access.course(teacher, course).members().stream()
                .filter(c -> "OPEN".equals(c.getStatus()))
                .map(c -> c.getId()).filter(id -> MaterialAccess.visible(audience, Set.of(id))).toList();
        if (groups.isEmpty()) return false;
        return !em.createQuery("""
                select m.id from ClassStudent m, User u where m.studentId = u.id
                and m.classId in :groups and m.deleted = false and m.status = 'ACTIVE'
                and u.id = :viewer and u.deleted = false and u.userType = 'STUDENT' and u.status = 'ENABLED'
                """, Long.class).setParameter("groups", groups).setParameter("viewer", viewer)
                .setMaxResults(1).getResultList().isEmpty();
    }

    private static BusinessException missing() {
        return new BusinessException(404, "原件不可用，请重新核对资料版本与可见班级");
    }
}
