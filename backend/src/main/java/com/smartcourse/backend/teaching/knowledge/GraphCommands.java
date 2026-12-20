package com.smartcourse.backend.teaching.knowledge;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.dto.TeachingRequests.*;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.service.KnowledgeLinkService;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class GraphCommands {
    private final KnowledgeNodeRepository nodes;
    private final KnowledgeEdgeRepository edges;
    private final GraphRevisions revisions;
    private final GraphRemovals removals;
    private final KnowledgeLinkService links;

    public GraphCommands(KnowledgeNodeRepository nodes, KnowledgeEdgeRepository edges, GraphRevisions revisions,
                         GraphRemovals removals, KnowledgeLinkService links) {
        this.links = links;
        this.removals = removals;
        this.nodes = nodes;
        this.edges = edges;
        this.revisions = revisions;
    }

    private Long courseOf(Long nodeId) {
        if (nodeId == null) throw new BusinessException(400, "请指定知识点");
        return nodes.courseOf(nodeId).orElseThrow(() -> new BusinessException(404, "知识点不存在或已删除"));
    }

    private KnowledgeNode member(Long courseId, Long id) {
        if (id == null) throw new BusinessException(400, "请指定知识点");
        return nodes.findById(id).filter(n -> !n.getDeleted() && courseId.equals(n.getCourseId()))
                .orElseThrow(() -> new BusinessException(400, "请选择同一课程中有效的知识点"));
    }

    private static String difficulty(String value) {
        if (value == null || value.isBlank()) return "基础";
        return switch (value) {
            case "EASY" -> "入门";
            case "MEDIUM" -> "基础";
            case "HARD" -> "进阶";
            case "入门", "基础", "进阶", "综合" -> value;
            default -> throw new BusinessException(400, "请选择有效的难度");
        };
    }

    private static Long nullableId(Long id) {
        return Long.valueOf(0L).equals(id) ? null : id;
    }

    private void checkNode(KnowledgeNode node, String originalName) {
        if (node.getNodeName() == null || node.getNodeName().isBlank() || node.getNodeName().strip().length() > 128) {
            throw new BusinessException(400, "知识点名称需要 1 到 128 个字符");
        }
        node.setNodeName(node.getNodeName().strip());
        if (!node.getNodeName().equals(originalName)
                && nodes.findByCourseIdAndDeletedFalse(node.getCourseId()).stream().anyMatch(other ->
                    !other.getId().equals(node.getId()) && node.getNodeName().equals(other.getNodeName().strip()))) {
            throw new BusinessException(409, "本课程已有同名知识点，请使用已有知识点或修改名称");
        }
        if (node.getLevel() < 0) throw new BusinessException(400, "层级不能为负数");
        if (node.getNodeCode() != null) {
            String code = node.getNodeCode().strip();
            if (code.length() > 64) throw new BusinessException(400, "知识点编码最多 64 个字符");
            if (!code.isEmpty() && nodes.findByCourseIdAndNodeCodeAndDeletedFalse(node.getCourseId(), code).stream()
                    .anyMatch(other -> !other.getId().equals(node.getId()))) {
                throw new BusinessException(409, "本课程已有相同的知识点编码");
            }
            node.setNodeCode(code.isEmpty() ? null : code);
        }
    }

    public KnowledgeNode createNode(String auth, CreateKnowledgeNodeRequest request, Long version) {
        Long courseId = request.courseId();
        var catalog = nullableId(request.catalogNodeId());
        revisions.beginEdit(auth, courseId, version).requireChapter(catalog);
        var parent = nullableId(request.parentId()) == null ? null : member(courseId, request.parentId());
        var node = new KnowledgeNode();
        node.setCourseId(courseId);
        node.setCatalogNodeId(catalog);
        node.setNodeName(request.nodeName());
        node.setNodeCode(request.nodeCode());
        node.setDescription(request.description());
        node.setDifficulty(difficulty(request.difficulty()));
        int minimumLevel = parent == null && version == null ? 1 : levelBelow(parent);
        node.setLevel(version == null || request.level() == null ? minimumLevel : request.level());
        if (node.getLevel() < minimumLevel) throw new BusinessException(400, "子节点层级须深于父节点");
        node.setParentId(nullableId(request.parentId()));
        node.setSourceType("MANUAL");
        node.setStatus("CONFIRMED");
        checkNode(node, null);
        nodes.save(node);
        if (parent != null) edges.save(newEdge(parent.getId(), node.getId(), "CONTAINS", BigDecimal.ONE));
        return node;
    }

    public KnowledgeNode updateNode(String auth, Long nodeId, UpdateKnowledgeNodeRequest request, Long version) {
        Long courseId = courseOf(nodeId);
        var course = revisions.beginEdit(auth, courseId, version);
        var node = member(courseId, nodeId);
        if (request.courseId() != null && !courseId.equals(request.courseId())) {
            throw new BusinessException(400, "不能更换知识点所属课程");
        }
        if (request.catalogNodeId() != null) {
            node.setCatalogNodeId(request.catalogNodeId() == 0 ? null : request.catalogNodeId());
            course.requireChapter(node.getCatalogNodeId());
        }
        String originalName = node.getNodeName();
        if (request.nodeName() != null) node.setNodeName(request.nodeName());
        if (request.nodeCode() != null) node.setNodeCode(request.nodeCode());
        if (request.description() != null) node.setDescription(request.description());
        if (request.difficulty() != null) node.setDifficulty(difficulty(request.difficulty()));
        if (request.parentId() != null || request.level() != null) {
            Integer level = version == null ? null : request.level();
            if (version == null && Long.valueOf(0).equals(request.parentId())) level = 1;
            changeHierarchy(node, request.parentId(), level);
        }
        checkNode(node, originalName);
        return node;
    }

    static int levelBelow(KnowledgeNode parent) {
        if (parent == null) return 0;
        if (parent.getLevel() == Integer.MAX_VALUE) throw new BusinessException(400, "上级层级过深");
        return parent.getLevel() + 1;
    }

    // An omitted parent leaves the hierarchy unchanged. Zero explicitly detaches the entire branch.
    private void changeHierarchy(KnowledgeNode node, Long requested, Integer level) {
        Long course = node.getCourseId();
        Long parent = requested == null ? node.getParentId() : Long.valueOf(0L).equals(requested) ? null : requested;
        Long id = node.getId();
        int minimum = levelBelow(parent == null ? null : member(course, parent));
        if (level != null && level < minimum) throw new BusinessException(400, "子节点层级须深于父节点");
        if (Objects.equals(parent, node.getParentId())) {
            if (level == null) return;
            if (nodes.findByParentIdAndDeletedFalse(id).stream().anyMatch(n -> n.getLevel() <= level))
                throw new BusinessException(400, "请检查父子层级");
            node.setLevel(level);
            return;
        }

        var group = nodes.findByCourseIdAndDeletedFalse(course);
        var relations = edges.inCourse(course);
        if (parent != null && relations.stream().noneMatch(e -> contains(e, parent, id))) {
            var replacement = newEdge(parent, id, "CONTAINS", BigDecimal.ONE);
            GraphRules.checkEdge(relations, replacement, group);
            edges.save(replacement);
        }
        rebase(group, node, parent, level == null ? minimum : level);
        relations.stream().filter(e -> contains(e, node.getParentId(), id)).forEach(e -> e.setDeleted(true));
        node.setParentId(parent);
    }

    // Shift only children linked by parentId. Independent concept links don't determine a node's level.
    static void rebase(List<KnowledgeNode> group, KnowledgeNode root, Long parent, int level) {
        var children = new HashMap<Long, List<KnowledgeNode>>();
        for (var n : group) {
            if (n.getParentId() != null) children.computeIfAbsent(n.getParentId(), k -> new ArrayList<>()).add(n);
        }
        long delta = (long) level - root.getLevel();
        var queue = new ArrayDeque<KnowledgeNode>();
        var seen = new HashSet<Long>();
        queue.add(root);
        while (!queue.isEmpty()) {
            var entry = queue.remove();
            if (!seen.add(entry.getId()) || entry.getId().equals(parent))
                throw new BusinessException(422, "父级不能形成循环，请勿选择当前节点或自己的下级");
            long shifted = entry.getLevel() + delta;
            if (shifted < 0 || shifted > Integer.MAX_VALUE) throw new BusinessException(400, "请检查分支层级");
            entry.setLevel((int) shifted);
            queue.addAll(children.getOrDefault(entry.getId(), List.of()));
        }
    }

    private boolean contains(KnowledgeEdge edge, Long parent, Long child) {
        return "CONTAINS".equals(edge.getRelationType()) && edge.getSourceNodeId().equals(parent)
                && edge.getTargetNodeId().equals(child);
    }

    public void deleteNode(String auth, Long nodeId, Long version) {
        Long courseId = courseOf(nodeId);
        revisions.beginEdit(auth, courseId, version);
        var node = member(courseId, nodeId);
        if (!nodes.findByParentIdAndDeletedFalse(nodeId).isEmpty()) {
            throw new BusinessException(409, "仍有子知识点，请先移动或删除下级知识点");
        }
        var incident = edges.inCourse(courseId).stream()
                .filter(e -> nodeId.equals(e.getSourceNodeId()) || nodeId.equals(e.getTargetNodeId())).toList();
        if (incident.stream().anyMatch(e -> "CONTAINS".equals(e.getRelationType()) && nodeId.equals(e.getSourceNodeId()))) {
            throw new BusinessException(409, "仍有子知识点，请先解除包含关系");
        }
        links.requireUnlinked(courseId, nodeId);
        removals.record(auth, node, incident);
        incident.forEach(e -> e.setDeleted(true));
        node.setDeleted(true);
    }

    private KnowledgeEdge newEdge(Long source, Long target, String type, BigDecimal weight) {
        var edge = new KnowledgeEdge();
        edge.setSourceNodeId(source);
        edge.setTargetNodeId(target);
        edge.setRelationType("PRECEDES".equals(type) ? "PREREQUISITE" : type);
        edge.setWeight(weight == null ? BigDecimal.ONE : weight);
        edge.setSourceType("MANUAL");
        return edge;
    }

    // Historical API interprets containment as structural. The versioned map also supports
    // concept-only links. Structural edits must update the parent pointer and levels atomically.
    public KnowledgeEdge createEdge(String auth, CreateKnowledgeEdgeRequest request, Long version) {
        return createEdge(auth, request, version, version == null);
    }

    public KnowledgeEdge createEdge(String auth, CreateKnowledgeEdgeRequest request, Long version, boolean structural) {
        Long courseId = courseOf(request.sourceNodeId());
        revisions.beginEdit(auth, courseId, version);
        var source = member(courseId, request.sourceNodeId());
        var target = member(courseId, request.targetNodeId());
        var edge = newEdge(request.sourceNodeId(), request.targetNodeId(), request.relationType(), request.weight());
        var existing = edges.inCourse(courseId);
        if (contains(edge, target.getParentId(), target.getId())) {
            var automatic = existing.stream().filter(e -> contains(e, target.getParentId(), target.getId())).findFirst();
            if (automatic.isPresent() && (request.weight() == null
                    || request.weight().compareTo(automatic.get().getWeight()) == 0)) return automatic.get();
        }
        validateRelation(courseId, existing, edge, source, target, structural);
        return edges.save(edge);
    }

    private void validateRelation(Long courseId, List<KnowledgeEdge> existing, KnowledgeEdge edge,
                                  KnowledgeNode source, KnowledgeNode target, boolean structural) {
        boolean contains = "CONTAINS".equals(edge.getRelationType());
        var group = contains ? nodes.findByCourseIdAndDeletedFalse(courseId) : List.<KnowledgeNode>of();
        GraphRules.checkEdge(existing, edge, group);
        if (!contains || !structural) return;
        if (target.getParentId() != null && !source.getId().equals(target.getParentId()))
            throw new BusinessException(409, "该知识点已有父级，请先解除原包含关系");
        rebase(group, target, source.getId(), levelBelow(source));
        target.setParentId(source.getId());
    }

    private KnowledgeEdge editableEdge(String auth, Long id, Long version) {
        Long courseId = edges.courseOf(id).orElseThrow(() -> new BusinessException(404, "关系不存在或已删除"));
        revisions.beginEdit(auth, courseId, version);
        var edge = edges.findById(id).filter(e -> !e.getDeleted())
                .orElseThrow(() -> new BusinessException(404, "关系不存在或已删除"));
        member(courseId, edge.getSourceNodeId());
        member(courseId, edge.getTargetNodeId());
        return edge;
    }

    private void detach(KnowledgeNode child, Long version) {
        rebase(nodes.findByCourseIdAndDeletedFalse(child.getCourseId()), child, null, version == null ? 1 : 0);
        child.setParentId(null);
    }

    public KnowledgeEdge updateEdge(String auth, Long id, UpdateKnowledgeEdgeRequest request, Long version) {
        return updateEdge(auth, id, request, version, version == null);
    }

    public KnowledgeEdge updateEdge(String auth, Long id, UpdateKnowledgeEdgeRequest request, Long version, boolean structural) {
        var edge = editableEdge(auth, id, version);
        Long courseId = courseOf(edge.getSourceNodeId());
        var existing = edges.inCourse(courseId);
        var previous = member(courseId, edge.getTargetNodeId());
        var source = member(courseId, request.sourceNodeId() == null ? edge.getSourceNodeId() : request.sourceNodeId());
        var target = member(courseId, request.targetNodeId() == null ? edge.getTargetNodeId() : request.targetNodeId());
        String type = request.relationType() == null ? edge.getRelationType() : request.relationType();
        if (contains(edge, previous.getParentId(), previous.getId()) &&
                (!"CONTAINS".equals(type) || !source.getId().equals(previous.getParentId()) || previous != target)) {
            if (!structural) throw new BusinessException(409, "请通过知识点调整父子关系或勾选同步层级");
            detach(previous, version);
        }
        edge.setSourceNodeId(source.getId());
        edge.setTargetNodeId(target.getId());
        edge.setRelationType("PRECEDES".equals(type) ? "PREREQUISITE" : type);
        if (request.weight() != null) edge.setWeight(request.weight());
        validateRelation(courseId, existing, edge, source, target, structural);
        return edge;
    }

    public void deleteEdge(String auth, Long id, Long version) {
        deleteEdge(auth, id, version, version == null);
    }

    public void deleteEdge(String auth, Long id, Long version, boolean syncHierarchy) {
        var edge = editableEdge(auth, id, version);
        var source = nodes.getReferenceById(edge.getSourceNodeId());
        var target = nodes.getReferenceById(edge.getTargetNodeId());
        boolean structural = contains(edge, target.getParentId(), target.getId());
        if (structural && !syncHierarchy) throw new BusinessException(409, "请通过知识点调整父子关系");
        removals.record(auth, edge, source, target);
        if (structural) detach(target, version);
        edge.setDeleted(true);
    }
}
