package com.smartcourse.backend.teaching.knowledge;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.teaching.knowledge.GraphRemovals.*;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess.Course;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Simulate adding exactly the deleted rows against the live course. No graph mutations in this class. */
@Component
class RecoveryPlan {
    record Hierarchy(List<KnowledgeNode> active, KnowledgeNode source, KnowledgeNode target, int level) {
        void restore() {
            GraphCommands.rebase(active, target, source.getId(), level);
            target.setParentId(source.getId());
        }
    }
    record Plan(Preview preview, KnowledgeNode node, List<KnowledgeEdge> edges, Hierarchy hierarchy) {}

    private final KnowledgeNodeRepository nodes;
    private final KnowledgeEdgeRepository edges;

    RecoveryPlan(KnowledgeNodeRepository nodes, KnowledgeEdgeRepository edges) {
        this.nodes = nodes;
        this.edges = edges;
    }

    Plan build(Course course, GraphRemoval receipt, long version) {
        var problems = new LinkedHashSet<String>();
        try { course.requireOpen(); }
        catch (BusinessException ex) { problems.add(ex.getMessage()); }
        var active = new ArrayList<>(nodes.findByCourseIdAndDeletedFalse(course.id()));
        var byId = active.stream().collect(Collectors.toMap(KnowledgeNode::getId, Function.identity()));
        KnowledgeNode removed = null;
        Node point = null;
        if (receipt.nodeId != null) {
            removed = nodes.findById(receipt.nodeId).filter(n -> course.id().equals(n.getCourseId()))
                    .filter(n -> Boolean.TRUE.equals(n.getDeleted()))
                    .orElseThrow(RecoveryPlan::changed);
            point = checkPoint(removed, course, byId, problems);
            active.add(removed);
            byId.put(removed.getId(), removed);
        }
        var index = new GraphRules.Batch(edges.inCourse(course.id()), active);
        var ids = receipt.ids();
        var prior = edges.findAllById(ids).stream().collect(Collectors.toMap(KnowledgeEdge::getId, Function.identity()));
        if (prior.size() != receipt.edgeCount) throw changed();
        var links = new ArrayList<Connection>();
        Hierarchy hierarchy = null;
        for (var id : ids) {
            var e = prior.get(id);
            if (e == null || !Boolean.TRUE.equals(e.getDeleted())) throw changed();
            var source = byId.get(e.getSourceNodeId());
            var target = byId.get(e.getTargetNodeId());
            String problem = null;
            if (source == null || target == null) {
                problem = "连线另一端已不可用，请先恢复对应知识点";
            } else {
                if (removed != null && source != removed && target != removed) throw changed();
                try {
                    index.append(e);
                    if (Boolean.TRUE.equals(receipt.structural)) {
                        if (target.getParentId() != null) throw new BusinessException(409, "知识点已有新的上级，请先核对");
                        hierarchy = new Hierarchy(active, source, target, GraphCommands.levelBelow(source));
                    }
                }
                catch (BusinessException ex) { problem = ex.getMessage(); }
            }
            links.add(new Connection(id, name(source, e.getSourceNodeId()), name(target, e.getTargetNodeId()),
                    e.getRelationType(), problem));
        }
        boolean ready = problems.isEmpty() && links.stream().noneMatch(l -> l.problem() != null);
        var preview = new Preview(Summary.of(receipt), version, point, links, List.copyOf(problems), ready);
        return new Plan(preview, removed, List.copyOf(prior.values()), hierarchy);
    }

    private static Node checkPoint(KnowledgeNode point, Course course, Map<Long,KnowledgeNode> active,
                                   Set<String> problems) {
        String code = point.getNodeCode();
        for (var other : active.values()) {
            if (code != null && !code.isBlank() && code.equals(other.getNodeCode())) problems.add("当前图谱已使用相同编码，请先核对并改名");
            if (other.getNodeName().strip().equals(point.getNodeName().strip())) problems.add("当前图谱有同名知识点，请先核对并改名");
        }
        String parent = null;
        if (point.getParentId() != null) {
            var ancestor = active.get(point.getParentId());
            parent = name(ancestor,point.getParentId());
            if (ancestor == null) problems.add("原上级知识点已删除，请先恢复上级");
            else if (point.getLevel() <= ancestor.getLevel()) problems.add("原上级的层级已变化，请先调整层级");
        }
        try { course.requireChapter(point.getCatalogNodeId()); }
        catch (BusinessException ex) { problems.add(ex.getMessage()); }
        return new Node(point.getId(), point.getNodeName(), code, point.getDescription(), parent);
    }

    private static String name(KnowledgeNode n, Long id) {
        return n == null ? "已移除的知识点 #" + id : n.getNodeName();
    }

    private static BusinessException changed() {
        return new BusinessException(409,"原始记录已变化，请刷新最近删除列表");
    }
}
