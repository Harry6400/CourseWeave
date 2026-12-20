package com.smartcourse.backend.teaching.service;

import io.swagger.v3.oas.annotations.media.Schema;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.AiKnowledgeGraphDraft;
import com.smartcourse.backend.teaching.dto.GraphSelection;
import com.smartcourse.backend.teaching.extraction.PythonExtractor;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import com.smartcourse.backend.teaching.knowledge.GraphRules;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Service
public class GraphImportService {
    @Schema(name = "GraphImportPreview")
    public record Preview(String id, AiKnowledgeGraphDraft draft, List<String> reused,
                          List<Integer> existingEdgeIndexes, long graphVersion, Instant expiresAt,
                          PythonExtractor.Review localReview, int omittedSuggestions) {}
    private record Pending(Long courseId, Long teacherId, long version, Instant expires, AiKnowledgeGraphDraft draft, Map<String,Long> reused, String origin) {}
    // Short-lived local previews. Never accept a graph supplied by the browser on confirmation.
    private final Map<String, Pending> pending = new LinkedHashMap<>();
    private final KnowledgeNodeRepository nodes;
    private final KnowledgeEdgeRepository edges;
    private final AiKnowledgeGraphService generator;
    private final TeacherCourseAccess access;
    private final GraphRevisions revisions;

    public GraphImportService(KnowledgeNodeRepository nodes,
                              KnowledgeEdgeRepository edges, AiKnowledgeGraphService generator,
                              TeacherCourseAccess access, GraphRevisions revisions) {
        this.revisions = revisions;
        this.access = access;
        this.nodes = nodes;
        this.edges = edges;
        this.generator = generator;
    }

    // Exact unique names only. An unrelated document may reuse the same model-generated K1 code.
    private Map<String, Long> match(List<KnowledgeNode> current, AiKnowledgeGraphDraft draft) {
        var byName = new HashMap<String, List<KnowledgeNode>>();
        for (var n : current) {
            byName.computeIfAbsent(n.getNodeName().strip(), key -> new ArrayList<>()).add(n);
        }
        var reused = new HashMap<String, Long>();
        var names = new HashSet<String>();
        var levels = new HashMap<String, Integer>();
        for (var n : draft.nodes()) {
            if (!names.add(n.name())) throw new BusinessException(409, "材料中有多个同名知识点，请拆分或明确名称：" + n.name());
            var found = byName.getOrDefault(n.name(), List.of());
            if (found.size() > 1 || found.size() == 1 && !"CONFIRMED".equals(found.get(0).getStatus())) {
                throw new BusinessException(409, "同名知识点有歧义，请先核对：" + n.name());
            }
            if (found.size() == 1) reused.put(n.code(), found.get(0).getId());
            levels.put(n.code(), found.isEmpty() ? n.level() : found.get(0).getLevel());
        }
        for (var n : draft.nodes()) {
            if (n.parentCode() == null) continue;
            if (levels.get(n.parentCode()) >= levels.get(n.code())) {
                throw new BusinessException(409, "复用后子节点层级须深于父级：" + n.name());
            }
            if (reused.containsKey(n.code())) {
                Long parent = reused.get(n.parentCode());
                if (parent == null || !parent.equals(byName.get(n.name()).get(0).getParentId())) {
                    throw new BusinessException(409, "同名知识点已有不同的父级，请先核对：" + n.name());
                }
            }
        }
        return reused;
    }

    private KnowledgeEdge relation(AiKnowledgeGraphDraft.Edge source, Map<String, Long> ids, String origin) {
        var edge = new KnowledgeEdge();
        edge.setSourceNodeId(ids.get(source.sourceCode()));
        edge.setTargetNodeId(ids.get(source.targetCode()));
        edge.setRelationType(source.relationType());
        edge.setWeight(BigDecimal.valueOf(source.weight()));
        edge.setSourceType(origin);
        return edge;
    }

    public Preview preview(String authorization, Long courseId, MultipartFile file) {
        return preview(authorization, courseId, file, "");
    }

    public Preview preview(String authorization, Long courseId, MultipartFile file, String guidance) {
        Long teacherId = access.requireTeacher(authorization, courseId);
        long version = revisions.current(courseId);
        return stage(courseId, teacherId, version, generator.generateDraft(courseId, file, guidance), null);
    }

    public Preview localPreview(String authorization, Long courseId, MultipartFile file) {
        Long teacherId = access.teacherId(authorization);
        var course = access.course(teacherId, courseId);
        course.requireOpen();
        if (!PythonCourse.TITLE.equals(course.name())) throw new BusinessException(400, "本地提取仅用于 Python 课程");
        long version = revisions.current(courseId);
        var extraction = LocalGraphMaterial.read(file);
        return stage(courseId, teacherId, version, extraction.draft(), extraction.review());
    }

    void expireBefore(Instant now) {
        synchronized (pending) {
            pending.values().removeIf(p -> !p.expires().isAfter(now));
        }
    }

    boolean active(String id) {
        synchronized (pending) {
            var value = pending.get(id);
            return value != null && value.expires().isAfter(Instant.now());
        }
    }

    void discard(String id) {
        synchronized (pending) {
            pending.remove(id);
        }
    }

    Preview stage(Long courseId, Long teacherId, long version, AiKnowledgeGraphDraft generated,
                          PythonExtractor.Review review) {
        String origin = review == null ? "AI" : "LOCAL";
        var draft = new AiKnowledgeGraphDraft(List.copyOf(generated.nodes()), List.copyOf(generated.edges()));
        var current = nodes.findByCourseIdAndDeletedFalse(courseId);
        var existing = edges.inCourse(courseId);
        if (version != revisions.current(courseId)) throw new BusinessException(409, "生成期间图谱已更新，请重新预览");
        var reused = match(current, draft);
        // Simulate the merged graph, including paths through nodes outside this document.
        var simulated = new HashMap<>(reused);
        long temporary = -1;
        for (var n : draft.nodes()) simulated.putIfAbsent(n.code(), temporary--);
        var topology = new GraphRules.Batch(existing, current);
        var unchanged = new ArrayList<Integer>();
        var accepted = new ArrayList<AiKnowledgeGraphDraft.Edge>();
        var reasons = new ArrayList<PythonExtractor.Rationale>();
        int omitted = 0;
        for (int i = 0; i < draft.edges().size(); i++) {
            var source = draft.edges().get(i);
            var edge = relation(source, simulated, origin);
            if (topology.exists(edge)) {
                unchanged.add(accepted.size());
            } else {
                try {
                    topology.append(edge);
                } catch (BusinessException ex) {
                    // A suggested teaching order is optional. Never let it reverse a teacher's existing path.
                    if (review == null || ex.getCode() != 422 || !"SEQUENCE".equals(review.links().get(i).kind())) throw ex;
                    omitted++;
                    continue;
                }
            }
            accepted.add(source);
            if (review != null) reasons.add(review.links().get(i));
        }
        if (omitted > 0) {
            draft = new AiKnowledgeGraphDraft(draft.nodes(), List.copyOf(accepted));
            review = new PythonExtractor.Review(review.units(), review.matchedUnits(), review.excluded(),
                    review.matches(), List.copyOf(reasons));
        }
        if (reused.size() == draft.nodes().size() && unchanged.size() == draft.edges().size()) {
            throw new BusinessException(409, "已有图谱已包含这些知识点和关系，无需重复导入");
        }
        String id = UUID.randomUUID().toString();
        Instant expires = Instant.now().plusSeconds(900);
        synchronized (pending) {
            expireBefore(Instant.now());
            if (pending.size() >= 64) pending.remove(pending.keySet().iterator().next());
            pending.put(id, new Pending(courseId, teacherId, version, expires, draft, Map.copyOf(reused), origin));
        }
        return new Preview(id, draft, List.copyOf(reused.keySet()), List.copyOf(unchanged), version, expires, review, omitted);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void confirm(String authorization, Long courseId, String id) {
        applyPreview(authorization, courseId, id, null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void confirmSelected(String authorization, Long courseId, String id, GraphSelection selection) {
        if (selection == null) throw new BusinessException(400, "请提交勾选范围");
        applyPreview(authorization, courseId, id, selection);
    }

    private void applyPreview(String authorization, Long courseId, String id, GraphSelection selection) {
        Long teacherId = access.requireTeacher(authorization, courseId);
        Pending preview;
        synchronized (pending) {
            preview = pending.get(id);
        }
        if (preview == null || !preview.expires().isAfter(Instant.now())
                || !courseId.equals(preview.courseId()) || !teacherId.equals(preview.teacherId())) {
            throw new BusinessException(409, "预览已失效，请重新生成");
        }
        if (selection == null && "LOCAL".equals(preview.origin()))
            throw new BusinessException(400, "本地提取需要核对关系并确认勾选范围");
        var draft = selection == null ? preview.draft() : selection.select(preview.draft());
        revisions.beginEdit(authorization, courseId, preview.version());
        if (!preview.expires().isAfter(Instant.now())) throw new BusinessException(409, "预览已过期，请重新生成");
        Map<String, Long> ids = new HashMap<>(preview.reused());
        if (selection != null) ids.keySet().retainAll(new HashSet<>(selection.nodeCodes()));
        var codes = new HashSet<String>();
        var stored = nodes.findByCourseIdAndDeletedFalse(courseId);
        if (!match(stored, draft).equals(ids)) {
            throw new BusinessException(409, "同名知识点已变化，请重新预览");
        }
        boolean changed = ids.size() < draft.nodes().size();
        for (var node : stored) codes.add(node.getNodeCode());
        for (var source : draft.nodes().stream()
                .sorted(Comparator.comparingInt(AiKnowledgeGraphDraft.Node::level)).toList()) {
            if (ids.containsKey(source.code())) continue;
            var node = new KnowledgeNode();
            node.setCourseId(courseId);
            String code = source.code();
            for (int i = 2; !codes.add(code); i++) code = source.code().substring(0, Math.min(54, source.code().length())) + "-" + i;
            node.setNodeCode(code);
            node.setNodeName(source.name());
            node.setDescription(source.description());
            node.setSourceLocation(source.location());
            node.setSourceQuote(source.quote());
            node.setDifficulty(source.difficulty());
            node.setLevel(source.level());
            node.setParentId(ids.get(source.parentCode()));
            node.setSourceType(preview.origin());
            node.setStatus("CONFIRMED");
            ids.put(source.code(), nodes.save(node).getId());
        }
        var topology = new GraphRules.Batch(edges.inCourse(courseId), stored);
        for (var source : draft.edges()) {
            var edge = relation(source, ids, preview.origin());
            if (topology.exists(edge)) continue;
            topology.append(edge);
            edges.save(edge);
            changed = true;
        }
        if (!changed) throw new BusinessException(409, "勾选项均已存在，请勾选新的知识点或关系");
        // The caller may still roll back the enclosing transaction after this method returns.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                discard(id);
            }
        });
    }
}
