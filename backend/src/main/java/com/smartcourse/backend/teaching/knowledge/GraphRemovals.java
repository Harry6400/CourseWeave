package com.smartcourse.backend.teaching.knowledge;

import io.swagger.v3.oas.annotations.media.Schema;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Restore an operation atomically, with the same identifiers. No course-wide overwrite or client-supplied rows. */
@Service
public class GraphRemovals {
    @Schema(name = "GraphRemovalSummary")
    public record Summary(long id, String kind, String label, long removedVersion, Instant removedAt, int edgeCount) {
        static Summary of(GraphRemoval removal) {
            return new Summary(removal.id, removal.nodeId != null ? "NODE" : "EDGE", removal.label,
                    removal.removedVersion, removal.removedAt, removal.edgeCount);
        }
    }
    public record Page(long graphVersion, List<Summary> items, boolean more) {}
    @Schema(name = "RemovedGraphNode")
    public record Node(long id, String name, String code, String description, String parent) {}
    public record Connection(long id, String source, String target, String relationType, String problem) {}
    @Schema(name = "GraphRemovalPreview")
    public record Preview(Summary summary, long graphVersion, Node node, List<Connection> edges,
                          List<String> problems, boolean restorable) {}
    @Schema(name = "GraphRestoreResult")
    public record Result(long graphVersion, Long nodeId, int edges) {}

    private final TeacherCourseAccess access;
    private final GraphRevisions revisions;
    private final RecoveryPlan plans;
    private final EntityManager em;

    public GraphRemovals(TeacherCourseAccess access, GraphRevisions revisions, RecoveryPlan plans, EntityManager em) {
        this.access = access;
        this.revisions = revisions;
        this.plans = plans;
        this.em = em;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void record(String auth, KnowledgeNode node, List<KnowledgeEdge> incident) {
        em.persist(new GraphRemoval(node.getCourseId(), access.teacherId(auth), revisions.current(node.getCourseId()),
                node.getId(), node.getNodeName(), incident.stream().map(KnowledgeEdge::getId).sorted().toList()));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void record(String auth, KnowledgeEdge edge, KnowledgeNode from, KnowledgeNode to) {
        var receipt = new GraphRemoval(from.getCourseId(), access.teacherId(auth), revisions.current(from.getCourseId()),
                null, from.getNodeName() + " → " + to.getNodeName(), List.of(edge.getId()));
        receipt.structural = "CONTAINS".equals(edge.getRelationType()) && from.getId().equals(to.getParentId());
        em.persist(receipt);
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Page page(String auth, Long course, Long before) {
        Long teacher = access.requireTeacher(auth, course);
        if (before != null && before < 1) throw new BusinessException(400, "请指定有效的分页位置");
        var items = em.createQuery("""
                select r from GraphRemoval r where r.courseId = :course and r.teacherId = :teacher
                and r.restoredVersion is null and r.id < :before order by r.id desc
                """,GraphRemoval.class).setParameter("course",course).setParameter("teacher",teacher)
                .setParameter("before",before == null ? Long.MAX_VALUE : before).setMaxResults(21).getResultList();
        return new Page(revisions.current(course), items.stream().limit(20).map(Summary::of).toList(), items.size()>20);
    }

    private GraphRemoval get(long id, Long course, Long teacher) {
        var r = em.find(GraphRemoval.class,id);
        if (r == null || !r.teacherId.equals(teacher) || !r.courseId.equals(course))
            throw new BusinessException(404, "未找到本课程的删除记录");
        if (r.restoredVersion != null) throw new BusinessException(409, "这次删除已恢复，请刷新图谱");
        return r;
    }

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Preview preview(String auth, Long course, long id, Long version) {
        var teacher = access.teacherId(auth);
        var scope = access.course(teacher, course);
        revisions.check(course, version);
        return plans.build(scope, get(id,course,teacher), version).preview();
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Result restore(String auth, Long course, long id, Long version) {
        if (version == null) throw new BusinessException(400,"请指定已核对的图谱版本");
        var scope = revisions.beginEdit(auth, course, version);
        var receipt = get(id,course,access.teacherId(auth));
        var plan = plans.build(scope,receipt,version);
        if (!plan.preview().restorable()) throw new BusinessException(409,"恢复条件不满足，请先核对冲突");
        if (plan.node() != null) plan.node().setDeleted(false);
        if (plan.hierarchy() != null) plan.hierarchy().restore();
        plan.edges().forEach(edge -> edge.setDeleted(false));
        receipt.restoredVersion = revisions.current(course);
        return new Result(receipt.restoredVersion, receipt.nodeId, receipt.edgeCount);
    }
}
