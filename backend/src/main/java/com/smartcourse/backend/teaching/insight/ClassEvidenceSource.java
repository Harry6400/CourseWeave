package com.smartcourse.backend.teaching.insight;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.service.MaterialEvidence.Hit;
import com.smartcourse.backend.teaching.service.PythonCourse;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.function.Consumer;

/** One authorized class in the caller's read-only snapshot. Never cache across requests. */
public final class ClassEvidenceSource {
    public record Excerpt(long resourceId, int revision, long edit, String title, Hit hit) {}

    private static final int MAX_MATERIALS = 400, MAX_CHARS = 2_000_000, MAX_HITS = 2000;
    private static final ObjectMapper JSON = new ObjectMapper();
    private final EntityManager em;
    private final Long course;
    private final Long room;
    private final Long teacher;

    private ClassEvidenceSource(EntityManager em, Long course, Long room, Long teacher) {
        this.em = em;
        this.course = course;
        this.room = room;
        this.teacher = teacher;
    }

    public static ClassEvidenceSource open(TeacherCourseAccess access, EntityManager em, String auth,
                                           Long courseId, Long classId) {
        var course = access.visibleCourse(auth, courseId);
        Long teacher = course.anchor().getTeacherId();
        if (!PythonCourse.TITLE.equals(course.name()))
            throw new BusinessException(400, "本功能仅支持 Python 课程");
        var room = course.members().stream().filter(c -> c.getId().equals(classId)).findFirst()
                .orElseThrow(() -> new BusinessException(403, "教学班不属于该课程"));
        if (!"OPEN".equals(room.getStatus())) throw new BusinessException(409, "教学班已归档");
        return new ClassEvidenceSource(em, courseId, classId, teacher);
    }

    public Long teacherId() { return teacher; }

    /** Deliver only matching excerpts from current editions. True means results are partial. */
    public boolean scan(Set<Long> nodes, Consumer<Excerpt> receive) {
        if (nodes.isEmpty()) return false;
        // Filter ACLs and current editions before loading any evidence JSON. Budget by size before fetching LOBs.
        var rows = em.createQuery("""
                select f.id, f.resourceTitle, m.revision, coalesce(m.citationVersion, m.lockVersion), length(m.confirmed)
                from MaterialEdition m, CourseResource f
                where f.id = m.id and f.classId = :course and m.courseId = :course
                  and f.deleted = false and f.uploaderId = :teacher
                  and (m.audience = '*' or (m.audience like ',%' and m.audience like :room)
                        or (m.audience like '*,%' and m.audience not like :room))
                  and length(m.confirmed) > 2
                order by f.id desc
                """, Tuple.class).setParameter("course", course).setParameter("teacher", teacher)
                .setParameter("room", "%," + room + ",%").setMaxResults(MAX_MATERIALS + 1).getResultList();
        int remaining = MAX_CHARS;
        int matched = 0;
        boolean partial = rows.size() > MAX_MATERIALS;
        var allowed = new LinkedHashMap<Long, Tuple>();
        for (var row : rows.subList(0, Math.min(rows.size(), MAX_MATERIALS))) {
            int size = ((Number) row.get(4)).intValue();
            if (size > remaining) {
                partial = true;
                continue;
            }
            remaining -= size;
            allowed.put(row.get(0, Long.class), row);
        }
        if (allowed.isEmpty()) return partial;
        var data = em.createQuery("""
                select e.id, e.confirmed from MaterialEdition e where e.id in :ids order by e.id desc
                """, Tuple.class).setParameter("ids", allowed.keySet()).getResultList();
        for (var row : data) {
            var id = row.get(0, Long.class);
            var meta = allowed.get(id);
            Hit[] hits;
            try {
                hits = JSON.readValue(row.get(1, String.class), Hit[].class);
            } catch (JsonProcessingException e) {
                partial = true;
                continue;
            }
            if (hits == null) { partial = true; continue; }
            for (var hit : hits) {
                if (hit == null || hit.nodeId() == null || hit.quote() == null || hit.quote().isBlank() || hit.quote().length() > 512
                        || hit.location() == null) {
                    partial = true;
                    continue;
                }
                if (!nodes.contains(hit.nodeId())) continue;
                if (matched++ == MAX_HITS) return true;
                receive.accept(new Excerpt(id, meta.get(2, Integer.class), meta.get(3, Long.class),
                        meta.get(1, String.class), hit));
            }
        }
        return partial;
    }
}
