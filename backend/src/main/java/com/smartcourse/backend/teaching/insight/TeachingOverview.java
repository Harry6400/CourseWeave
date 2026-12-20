package com.smartcourse.backend.teaching.insight;

import io.swagger.v3.oas.annotations.media.Schema;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.repository.ClassStudentRepository;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** A teacher dashboard never needs a student record, file URL, full material or the body of a graph node. */
@Service
public class TeachingOverview {
    private static final int MAX_POINTS = 4_000, MAX_LINKS = 60_000;
    public record Room(long id, String className, String semester, String status, long studentCount) {}
    public record Topic(long id, String nodeName, String nodeCode, int level, long courseId, String status,
                        Long parentId) {}
    public record Prerequisite(long id, long sourceNodeId, long targetNodeId, String relationType) {}
    public record Topology(long courseId, long graphVersion, List<Topic> nodes, List<Prerequisite> edges) {}
    public record Recent(long id, String resourceTitle, String fileName, LocalDateTime createdAt) {}
    @Schema(name = "TeachingOverviewSummary")
    public record Summary(List<Room> rooms, long studentCount, long confirmedCount, Topology graph,
                          long resourceCount, List<Recent> recent, List<Long> linked, boolean partial,
                          boolean hasOtherCourses) {}
    public record CourseRoom(long id, long courseId, String courseName, String className, long studentCount) {}
    public record AllCourses(List<CourseRoom> rooms, long studentCount, long nodeCount,
                             long resourceCount, List<Recent> recent) {}

    private final TeacherCourseAccess access;
    private final GraphRevisions revisions;
    private final ClassStudentRepository roster;
    private final EntityManager em;

    public TeachingOverview(TeacherCourseAccess access, GraphRevisions revisions, ClassStudentRepository roster,
                            EntityManager em) {
        this.access = access;
        this.revisions = revisions;
        this.roster = roster;
        this.em = em;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Summary read(String auth) {
        var courses = access.visibleCourses(auth);
        var members = courses.stream()
                .flatMap(course -> course.members().stream())
                .filter(TeacherCourseAccess::pythonClass).toList();
        if (members.isEmpty()) return new Summary(List.of(), 0, 0, null, 0, List.of(), List.of(), false, !courses.isEmpty());
        var ids = members.stream().map(r -> r.getId()).toList();
        long course = ids.get(0);
        var sizes = new HashMap<Long, Long>();
        for (var size : roster.studentCounts(ids)) sizes.put(size.getGroupId(), size.getAmount());
        var rooms = members.stream().map(c -> new Room(c.getId(), c.getClassName(), c.getSemester(),
                c.getStatus(), sizes.getOrDefault(c.getId(), 0L))).toList();
        long students = roster.distinctStudents(ids);
        Topology graph = topology(course);
        long confirmed = graph != null ? graph.nodes().size() : em.createQuery("""
                select count(n.id) from KnowledgeNode n
                where n.courseId = :course and n.deleted = false and n.status = 'CONFIRMED'
                """, Long.class).setParameter("course", course).getSingleResult();
        var known = new HashSet<Long>();
        if (graph != null) graph.nodes().forEach(n -> known.add(n.id()));
        var materials = new OverviewMaterials(em).read(ids, known);
        return new Summary(rooms, students, confirmed, graph, materials.count(), materials.recent(),
                materials.linked(), materials.partial(), courses.size() > 1);
    }

    /** Separate scope from the Python lesson. No full graph or file contents are needed for totals. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AllCourses all(String auth) {
        var courses = access.visibleCourses(auth);
        if (courses.isEmpty()) return new AllCourses(List.of(), 0, 0, 0, List.of());
        var ids = courses.stream().flatMap(c -> c.members().stream()).map(r -> r.getId()).toList();
        var sizes = new HashMap<Long, Long>();
        for (var size : roster.studentCounts(ids)) sizes.put(size.getGroupId(), size.getAmount());
        var rooms = courses.stream().flatMap(c -> c.members().stream().map(r -> new CourseRoom(
                r.getId(), c.id(), c.name(), r.getClassName(), sizes.getOrDefault(r.getId(), 0L))))
                .sorted(Comparator.comparingLong(CourseRoom::id)).toList();
        var anchors = courses.stream().map(TeacherCourseAccess.Course::id).toList();
        long nodes = em.createQuery("""
                select count(n.id) from KnowledgeNode n where n.deleted = false and n.courseId in :ids
                """, Long.class).setParameter("ids", anchors).getSingleResult();
        var files = new OverviewMaterials(em).read(ids, Set.of(), 6);
        return new AllCourses(rooms, roster.distinctStudents(ids), nodes, files.count(), files.recent());
    }

    // The dashboard shows only the confirmed prerequisite network. Never return a truncated path.
    private Topology topology(long course) {
        long version = revisions.current(course);
        var points = em.createQuery("""
                select n.id, n.nodeName, n.nodeCode, n.level, n.parentId from KnowledgeNode n
                where n.courseId = :course and n.deleted = false and n.status = 'CONFIRMED' order by n.id
                """, Tuple.class).setParameter("course", course).setMaxResults(MAX_POINTS + 1).getResultList();
        if (points.size() > MAX_POINTS) return null;
        var known = new HashSet<Long>();
        points.forEach(p -> known.add(p.get(0,Long.class)));
        var rows = em.createQuery("""
                select e.id, s.id, t.id, e.relationType from KnowledgeEdge e, KnowledgeNode s, KnowledgeNode t
                where e.sourceNodeId = s.id and e.targetNodeId = t.id and e.deleted = false
                and e.relationType in ('PREREQUISITE','PRECEDES','CONTAINS') and s.courseId = :course and t.courseId = :course
                and s.deleted = false and s.status = 'CONFIRMED' and t.deleted = false and t.status = 'CONFIRMED'
                order by e.id
                """, Tuple.class).setParameter("course", course).setMaxResults(MAX_LINKS + 1).getResultList();
        if (rows.size() > MAX_LINKS) return null;
        // Keep hierarchy separate so it can never change reach or add a prerequisite to a lesson.
        var groups = new HashMap<Long,Long>();
        var edges = new ArrayList<Prerequisite>();
        for (var r : rows) {
            var source = r.get(1,Long.class);
            var target = r.get(2,Long.class);
            if ("CONTAINS".equals(r.get(3,String.class))) groups.putIfAbsent(target, source);
            else edges.add(new Prerequisite(r.get(0,Long.class), source, target, "PREREQUISITE"));
        }
        var topics = points.stream().map(r -> {
            var id = r.get(0,Long.class);
            var parent = r.get(4,Long.class);
            if (!known.contains(parent)) parent = groups.get(id);
            return new Topic(id, r.get(1,String.class), r.get(2,String.class),
                    Objects.requireNonNullElse(r.get(3,Integer.class), 0), course, "CONFIRMED", parent);
        }).toList();
        return new Topology(course, version, topics, edges);
    }
}
