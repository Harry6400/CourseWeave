package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.dto.TeachingRequests.*;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.smartcourse.backend.teaching.service.GraphRules.CONTAINS;

@Service
@Transactional
public class KnowledgeGraphService {
    private final KnowledgeNodeRepository nodes;
    private final KnowledgeEdgeRepository edges;
    private final TeachingClassRepository classes;
    private final TeacherCourseAccess access;
    private final KnowledgeLinkService links;

    public KnowledgeGraphService(KnowledgeNodeRepository nodes, KnowledgeEdgeRepository edges,
                                 TeachingClassRepository classes, TeacherCourseAccess access, KnowledgeLinkService links) {
        this.nodes = nodes;
        this.edges = edges;
        this.classes = classes;
        this.access = access;
        this.links = links;
    }

    private void lock(String auth, Long courseId) {
        var teacher = access.teacherId(auth);
        if (courseId == null) throw new BusinessException(400, "请指定课程");
        // Acquire the lock before any managed course is loaded, including its catalog JSON.
        classes.lockForGraphImport(courseId).filter(c -> teacher.equals(c.getTeacherId()))
                .orElseThrow(() -> new BusinessException(403, "无权操作此课程"));
        access.requireTeacher(auth, courseId);
    }

    private Long fromNode(Long id) {
        if (id == null) throw new BusinessException(400, "请指定知识点");
        Long courseId = nodes.courseForNode(id);
        if (courseId == null) throw new BusinessException(404, "知识点不存在或已删除");
        return courseId;
    }

    private static String name(String value) {
        if (value == null || value.isBlank() || value.strip().length() > 128) {
            throw new BusinessException(400, "请输入 1 到 128 个字符的知识点名称");
        }
        return value.strip();
    }

    private static String code(String value) {
        if (value == null || value.isBlank()) return null;
        if (value.strip().length() > 64) throw new BusinessException(400, "知识点编码不能超过 64 个字符");
        return value.strip();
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

    // Dirty checking applies node, edge and level edits in one transaction. The teacher may
    // still rename a node to repair an existing duplicate without having to fix all old data.
    private void checkIdentity(KnowledgeNode node, String newName, String newCode, Collection<KnowledgeNode> course) {
        for (var other : course) {
            if (Objects.equals(other.getId(), node.getId())) continue;
            if (!Objects.equals(newName, node.getNodeName()) && newName.equals(other.getNodeName().strip())) {
                throw new BusinessException(409, "本课程已有同名知识点，请使用已有知识点或修改名称");
            }
            if (newCode != null && !newCode.equals(node.getNodeCode()) && newCode.equals(other.getNodeCode())) {
                throw new BusinessException(409, "本课程已有该知识点编码，请更换编码");
            }
        }
        node.setNodeName(newName);
        node.setNodeCode(newCode);
    }

    public KnowledgeNode createNode(String auth, CreateKnowledgeNodeRequest input) {
        lock(auth, input.courseId());
        var catalogId = nullableId(input.catalogNodeId());
        links.validateCatalog(input.courseId(), catalogId);
        var node = new KnowledgeNode();
        Long parent = nullableId(input.parentId());
        checkIdentity(node, name(input.nodeName()), code(input.nodeCode()),
                nodes.findByCourseIdAndDeletedFalse(input.courseId()));
        node.setCourseId(input.courseId());
        node.setCatalogNodeId(catalogId);
        node.setDescription(input.description());
        node.setDifficulty(difficulty(input.difficulty()));
        node.setLevel(1);
        node.setSourceType("MANUAL");
        node.setStatus("CONFIRMED");
        nodes.save(node);
        if (parent != null) setParent(load(input.courseId()), node, parent);
        return node;
    }

    public KnowledgeNode updateNode(String auth, Long id, UpdateKnowledgeNodeRequest input) {
        var graph = lockForNode(auth, id);
        KnowledgeNode node = graph.node(id);
        if (input.courseId() != null && !node.getCourseId().equals(input.courseId())) {
            throw new BusinessException(400, "不能更换知识点所属课程");
        }
        if (input.catalogNodeId() != null) {
            Long catalogId = nullableId(input.catalogNodeId());
            links.validateCatalog(node.getCourseId(), catalogId);
            node.setCatalogNodeId(catalogId);
        }
        checkIdentity(node, input.nodeName() == null ? node.getNodeName() : name(input.nodeName()),
                input.nodeCode() == null ? node.getNodeCode() : code(input.nodeCode()), graph.nodes.values());
        if (input.description() != null) node.setDescription(input.description());
        if (input.difficulty() != null) node.setDifficulty(difficulty(input.difficulty()));
        if (input.parentId() != null) setParent(graph, node, nullableId(input.parentId()));
        return node;
    }

    public void deleteNode(String auth, Long id) {
        var graph = lockForNode(auth, id);
        KnowledgeNode node = graph.node(id);
        if (graph.nodes.values().stream().anyMatch(child -> id.equals(child.getParentId()))
                || graph.edges.stream().anyMatch(e -> CONTAINS.equals(e.getRelationType()) && id.equals(e.getSourceNodeId()))) {
            throw new BusinessException(409, "仍有子知识点，请先调整它们的父级");
        }
        links.requireUnlinked(node.getCourseId(), id);
        for (var edge : graph.edges) {
            if (id.equals(edge.getSourceNodeId()) || id.equals(edge.getTargetNodeId())) edge.setDeleted(true);
        }
        node.setDeleted(true);
    }

    private void setParent(Graph graph, KnowledgeNode child, Long parent) {
        Long id = child.getId();
        KnowledgeEdge keep = null;
        for (var edge : graph.edges) {
            if (!CONTAINS.equals(edge.getRelationType()) || !edge.getTargetNodeId().equals(id)) continue;
            if (keep == null && edge.getSourceNodeId().equals(parent)) keep = edge;
            else edge.setDeleted(true);
        }
        child.setParentId(null);
        if (parent != null && keep == null) {
            graph.node(parent);
            graph.rules().add(parent, id, CONTAINS);
            var edge = new KnowledgeEdge();
            edge.setSourceType("MANUAL");
            edge.setSourceNodeId(parent);
            edge.setTargetNodeId(id);
            edge.setRelationType(CONTAINS);
            edge.setWeight(BigDecimal.ONE);
            graph.edges.add(edges.save(edge));
        }
        graph.syncHierarchy(id);
    }

    public KnowledgeEdge createEdge(String auth, CreateKnowledgeEdgeRequest input) {
        var graph = lockForNode(auth, input.sourceNodeId());
        Long source = input.sourceNodeId();
        Long target = input.targetNodeId();
        graph.node(source);
        graph.node(target);
        String type = GraphRules.type(input.relationType());
        if (CONTAINS.equals(type)) {
            // Older clients send a second POST after creating a node with parentId.
            for (var edge : graph.edges) {
                if (type.equals(edge.getRelationType()) && source.equals(edge.getSourceNodeId())
                        && target.equals(edge.getTargetNodeId())) {
                    graph.syncHierarchy(target);
                    return edge;
                }
            }
            // A legacy parentId without the matching edge can be repaired explicitly.
            if (source.equals(graph.node(target).getParentId())) graph.node(target).setParentId(null);
        }
        graph.rules().add(source, target, type);
        var edge = new KnowledgeEdge();
        edge.setSourceType("MANUAL");
        edge.setSourceNodeId(source);
        edge.setTargetNodeId(target);
        edge.setRelationType(type);
        edge.setWeight(weight(input.weight()));
        graph.edges.add(edges.save(edge));
        if (CONTAINS.equals(type)) graph.syncHierarchy(target);
        return edge;
    }

    public KnowledgeEdge updateEdge(String auth, Long id, UpdateKnowledgeEdgeRequest input) {
        var graph = lockForEdge(auth, id);
        var edge = graph.edge(id);
        Long source = input.sourceNodeId() == null ? edge.getSourceNodeId() : input.sourceNodeId();
        Long target = input.targetNodeId() == null ? edge.getTargetNodeId() : input.targetNodeId();
        graph.node(source);
        graph.node(target);
        String type = GraphRules.type(input.relationType() == null ? edge.getRelationType() : input.relationType());
        graph.remove(edge);
        graph.rules().add(source, target, type);
        edge.setDeleted(false);
        edge.setSourceNodeId(source);
        edge.setTargetNodeId(target);
        edge.setRelationType(type);
        if (input.weight() != null) edge.setWeight(weight(input.weight()));
        if (CONTAINS.equals(type)) graph.syncHierarchy(target);
        return edge;
    }

    public void deleteEdge(String auth, Long id) {
        Graph graph = lockForEdge(auth, id);
        graph.remove(graph.edge(id));
    }

    private static BigDecimal weight(BigDecimal value) {
        if (value == null) return BigDecimal.ONE;
        if (value.signum() <= 0 || value.compareTo(new BigDecimal("999.99")) > 0 || value.stripTrailingZeros().scale() > 2) {
            throw new BusinessException(400, "关系权重须为不超过 999.99 的正数，最多两位小数");
        }
        return value;
    }

    private Graph lockForNode(String auth, Long id) {
        Long course = fromNode(id);
        lock(auth, course);
        return load(course);
    }

    private Graph lockForEdge(String auth, Long id) {
        Long course = edges.courseForEdge(id);
        if (course == null) throw new BusinessException(404, "关系不存在或已删除");
        lock(auth, course);
        return load(course);
    }

    private Graph load(Long course) {
        Map<Long, KnowledgeNode> byId = new HashMap<>();
        nodes.findByCourseIdAndDeletedFalse(course).forEach(node -> byId.put(node.getId(), node));
        return new Graph(byId, new ArrayList<>(edges.activeInCourse(course)));
    }

    private record Graph(Map<Long, KnowledgeNode> nodes, List<KnowledgeEdge> edges) {
        KnowledgeNode node(Long id) {
            var found = nodes.get(id);
            if (found == null) throw new BusinessException(400, "请选择同一课程中有效的知识点");
            return found;
        }

        KnowledgeEdge edge(Long id) {
            return edges.stream().filter(e -> id.equals(e.getId())).findFirst()
                    .orElseThrow(() -> new BusinessException(404, "关系不存在或已删除"));
        }

        GraphRules<Long> rules() {
            var rules = new GraphRules<Long>();
            for (var e : edges) {
                if (!e.getDeleted()) rules.existing(e.getSourceNodeId(), e.getTargetNodeId(), e.getRelationType());
            }
            for (var n : nodes.values()) {
                if (n.getParentId() != null && nodes.containsKey(n.getParentId())) {
                    rules.existing(n.getParentId(), n.getId(), CONTAINS);
                }
            }
            return rules;
        }

        void remove(KnowledgeEdge edge) {
            edge.setDeleted(true);
            if (CONTAINS.equals(edge.getRelationType())) {
                Long child = edge.getTargetNodeId();
                if (edge.getSourceNodeId().equals(node(child).getParentId())) node(child).setParentId(null);
                syncHierarchy(child);
            }
        }

        void syncHierarchy(Long child) {
            var rules = rules();
            node(child).setParentId(rules.parent(child));
            Map<Long, List<Long>> children = new HashMap<>();
            for (Long id : nodes.keySet()) {
                Long parent = rules.parent(id);
                if (parent != null) children.computeIfAbsent(parent, ignored -> new ArrayList<>()).add(id);
            }
            int rootLevel = rules.level(child);
            node(child).setLevel(rootLevel);
            var queue = new ArrayDeque<Long>();
            queue.add(child);
            while (!queue.isEmpty()) {
                Long parent = queue.remove();
                for (var id : children.getOrDefault(parent, List.of())) {
                    node(id).setLevel(node(parent).getLevel() + 1);
                    queue.add(id);
                }
            }
        }
    }
}
