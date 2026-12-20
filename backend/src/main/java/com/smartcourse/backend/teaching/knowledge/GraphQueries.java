package com.smartcourse.backend.teaching.knowledge;

import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import com.smartcourse.backend.teaching.service.PythonCourse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GraphQueries {
    private final TeacherCourseAccess access;
    private final GraphRevisions revisions;
    private final KnowledgeNodeRepository nodes;
    private final KnowledgeEdgeRepository edges;

    public GraphQueries(TeacherCourseAccess access, GraphRevisions revisions,
                        KnowledgeNodeRepository nodes, KnowledgeEdgeRepository edges) {
        this.access = access;
        this.revisions = revisions;
        this.nodes = nodes;
        this.edges = edges;
    }

    public record GraphVersion(Long courseId, long graphVersion) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public GraphVersion graphVersion(String auth, Long courseId) {
        access.requireTeacher(auth, courseId);
        return new GraphVersion(courseId, revisions.current(courseId));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Map<String, Object> graph(String auth, Long courseId) {
        var version = graphVersion(auth, courseId);
        return Map.of("courseId", version.courseId(), "graphVersion", version.graphVersion(),
                "nodes", nodes.findByCourseIdAndDeletedFalse(courseId), "edges", edges.inCourse(courseId));
    }

    public record ClassOption(Long id, String className, String status) {}

    public List<Map<String, Object>> courses(String auth) {
        return access.courses(access.teacherId(auth)).stream().map(course -> {
            var row = course.anchor();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("id", course.id());
            result.put("courseName", course.name());
            if (PythonCourse.TITLE.equals(course.name())) result.put("courseKey", PythonCourse.key(row.getTeacherId()));
            result.put("className", row.getClassName());
            result.put("semester", row.getSemester());
            result.put("classes", course.members().stream()
                    .map(c -> new ClassOption(c.getId(), c.getClassName(), c.getStatus())).toList());
            return result;
        }).toList();
    }
}
