package com.smartcourse.backend.teaching.knowledge;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.PythonAdditions.*;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PythonAdditionService {
    private final TeacherCourseAccess access;
    private final GraphRevisions revisions;
    private final KnowledgeNodeRepository nodes;
    private final KnowledgeEdgeRepository edges;

    public PythonAdditionService(TeacherCourseAccess access, GraphRevisions revisions,
                                 KnowledgeNodeRepository nodes, KnowledgeEdgeRepository edges) {
        this.access = access;
        this.revisions = revisions;
        this.nodes = nodes;
        this.edges = edges;
    }

    private PythonAdditionPlan plan(TeacherCourseAccess.Course course, long version, List<String> codes) {
        if (!TeacherCourseAccess.pythonClass(course.anchor()))
            throw new BusinessException(400, "全课模板仅适用于 Python 课程");
        var current = nodes.findByCourseIdAndDeletedFalse(course.id());
        if (current.isEmpty()) throw new BusinessException(409, "课程尚无知识点，请先使用模板创建图谱");
        var template = PythonMap.courseTemplate(course.id());
        return PythonAdditionPlan.build(course.id(), version, codes, template.nodes(), template.edges(),
                current, edges.inCourse(course.id()));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Preview preview(String auth, Selection request) {
        var course = access.course(access.teacherId(auth), request.courseId());
        course.requireOpen();
        revisions.check(course.id(), request.expectedVersion());
        return plan(course, request.expectedVersion(), request.codes()).preview();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Receipt confirm(String auth, Confirmation request) {
        if (request.expectedVersion() == null || request.expectedVersion() < 0)
            throw new BusinessException(400, "请指定预览使用的图谱版本");
        if (request.codes() == null || request.codes().isEmpty())
            throw new BusinessException(400, "请至少选择一个缺失知识点");
        if (request.fingerprint() == null || request.fingerprint().isBlank())
            throw new BusinessException(400, "请先核对本次增补预览");
        // beginEdit acquires the same lock used by manual edits, imports, and graph recovery.
        // Rebuilding under that lock binds this transaction to the exact reviewed template and selection.
        var course = revisions.beginEdit(auth, request.courseId(), request.expectedVersion());
        var plan = plan(course, request.expectedVersion(), request.codes());
        if (!plan.preview().fingerprint().equals(request.fingerprint()))
            throw new BusinessException(409, "模板、选择或关联已变化，请重新预览后确认");

        var ids = new HashMap<>(plan.existingIds());
        var added = new LinkedHashMap<String, Long>();
        for (var point : plan.additions()) {
            var row = nodes.save(point.entity(course.id(), ids));
            ids.put(point.item().code(), row.getId());
            added.put(point.item().code(), row.getId());
        }
        var links = plan.links().stream().map(link -> link.entity(ids)).toList();
        edges.saveAll(links);
        return new Receipt(course.id(), revisions.current(course.id()), added.size(), links.size(), added);
    }
}
