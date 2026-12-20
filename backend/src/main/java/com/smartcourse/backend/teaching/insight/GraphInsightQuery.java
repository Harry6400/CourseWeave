package com.smartcourse.backend.teaching.insight;

import io.swagger.v3.oas.annotations.media.Schema;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Sparse, per-class projection. Only counts and revision identifiers may cross the HTTP boundary. */
@Service
public class GraphInsightQuery {
    public record Point(long nodeId, int quotes, int designs, int observed, int passed, int needsPractice, int pending) {}
    @Schema(name = "GraphInsightReport")
    public record Report(long courseId, long classId, long graphVersion, long revision,
                         boolean partialMaterials, boolean partialNotebook, List<Point> nodes) {}

    private static final int MAX_NODES = 4000;
    private final TeacherCourseAccess access;
    private final GraphRevisions revisions;
    private final EntityManager em;

    public GraphInsightQuery(TeacherCourseAccess access, GraphRevisions revisions, EntityManager em) {
        this.access = access;
        this.revisions = revisions;
        this.em = em;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Report read(String auth, Long courseId, Long classId, Long graphVersion) {
        var materials = ClassEvidenceSource.open(access, em, auth, courseId, classId);
        revisions.check(courseId, graphVersion);
        var topics = em.createQuery("""
                select n.id, n.nodeName from KnowledgeNode n
                where n.courseId = :course and n.deleted = false and n.status = 'CONFIRMED'
                order by n.id
                """, Tuple.class).setParameter("course", courseId).setMaxResults(MAX_NODES + 1).getResultList();
        // A sliced graph would make duplicate topic names look unambiguous.
        if (topics.size() > MAX_NODES) throw new BusinessException(413, "班级视角最多核对 4000 个知识点，可继续浏览原图");
        var names = new LinkedHashMap<Long, String>();
        topics.forEach(t -> names.put(t.get(0, Long.class), t.get(1, String.class)));

        var notebook = em.createQuery("""
                select b.revision, case when length(b.content) <= 400000 then b.content else null end
                from TeachingNotebook b
                where b.classId = :room and b.courseId = :course and b.teacherId = :teacher
                """, Tuple.class).setParameter("room", classId).setParameter("course", courseId)
                .setParameter("teacher", materials.teacherId()).getResultList();
        var book = notebook.isEmpty() ? NotebookCoverage.empty(false)
                : NotebookCoverage.project(notebook.get(0).get(1, String.class), graphVersion, names);
        long revision = notebook.isEmpty() ? 0 : notebook.get(0).get(0, Long.class) + 1;

        var quotes = new HashMap<Long, Integer>();
        boolean partial = materials.scan(names.keySet(), source -> quotes.merge(source.hit().nodeId(), 1, Integer::sum));
        var rows = new ArrayList<Point>();
        for (var id : names.keySet()) {
            int count = quotes.getOrDefault(id, 0);
            int designs = book.designs().getOrDefault(id, 0);
            var outcome = book.outcomes().get(id);
            if (outcome != null) {
                rows.add(new Point(id, count, designs, outcome.people(), outcome.passed(),
                        outcome.needsPractice(), outcome.pending()));
            } else if (count > 0 || designs > 0) {
                rows.add(new Point(id, count, designs, 0, 0, 0, 0));
            }
        }
        return new Report(courseId, classId, graphVersion, revision, partial, book.partial(), List.copyOf(rows));
    }
}
