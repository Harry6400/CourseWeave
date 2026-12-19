package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.AiKnowledgeGraphDraft;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class GraphImportService {
    public record Conflict(String code, String reason) {}
    public record Preview(String id, AiKnowledgeGraphDraft draft, List<Conflict> conflicts) {}
    private record Pending(Long courseId, Long teacherId, Instant expires, boolean append, Preview preview) {}
    // Only the codes to retain cross back from the browser. Original evidence stays server-side.
    private final Map<String, Pending> pending = new LinkedHashMap<>();
    private final TeachingClassRepository classes;
    private final KnowledgeNodeRepository nodes;
    private final KnowledgeEdgeRepository edges;
    private final AiKnowledgeGraphService generator;
    private final TeacherCourseAccess access;

    public GraphImportService(TeachingClassRepository classes, KnowledgeNodeRepository nodes,
                              KnowledgeEdgeRepository edges, AiKnowledgeGraphService generator, TeacherCourseAccess access) {
        this.classes = classes;
        this.nodes = nodes;
        this.edges = edges;
        this.generator = generator;
        this.access = access;
    }

    private List<KnowledgeNode> current(Long courseId, boolean append) {
        var existing = nodes.findByCourseIdAndDeletedFalse(courseId);
        if (!append && !existing.isEmpty()) {
            throw new BusinessException(409, "课程已有图谱，请刷新查看。现有内容已保留");
        }
        return existing;
    }

    public Preview preview(String auth, Long courseId, MultipartFile file) {
        return preview(auth, courseId, file, false);
    }

    public Preview preview(String auth, Long courseId, MultipartFile file, boolean append) {
        Long teacherId = access.requireTeacher(auth, courseId);
        var existing = current(courseId, append);
        var draft = reserveCodes(generator.generateDraft(courseId, file), existing);
        String id = UUID.randomUUID().toString();
        var result = new Preview(id, draft, conflicts(existing, draft.nodes()));
        synchronized (pending) {
            pending.values().removeIf(p -> p.expires().isBefore(Instant.now()));
            if (pending.size() >= 64) pending.remove(pending.keySet().iterator().next());
            pending.put(id, new Pending(courseId, teacherId, Instant.now().plusSeconds(900), append, result));
        }
        return result;
    }

    // Codes such as K1 are local to each generated draft, not evidence of identity.
    // Allocate before preview and translate every reference; never merge by name or code.
    private AiKnowledgeGraphDraft reserveCodes(AiKnowledgeGraphDraft draft, List<KnowledgeNode> existing) {
        Set<String> used = new HashSet<>();
        existing.forEach(node -> used.add(node.getNodeCode()));
        Set<String> reserved = new HashSet<>();
        draft.nodes().forEach(node -> reserved.add(node.code()));
        Map<String, String> replacements = new HashMap<>();
        for (var node : draft.nodes()) {
            String code = node.code();
            String candidate = code;
            if (used.contains(candidate)) {
                int i = 2;
                do {
                    String suffix = "-" + i++;
                    int length = Math.min(code.length(), 64 - suffix.length());
                    if (Character.isHighSurrogate(code.charAt(length - 1))) length--;
                    candidate = code.substring(0, length) + suffix;
                } while (reserved.contains(candidate) || used.contains(candidate));
            }
            used.add(candidate);
            replacements.put(code, candidate);
        }
        return new AiKnowledgeGraphDraft(
                draft.nodes().stream().map(n -> new AiKnowledgeGraphDraft.Node(n.name(), replacements.get(n.code()),
                        n.description(), n.difficulty(), n.level(), replacements.get(n.parentCode()),
                        n.location(), n.quote())).toList(),
                draft.edges().stream().map(e -> new AiKnowledgeGraphDraft.Edge(replacements.get(e.sourceCode()),
                        replacements.get(e.targetCode()), e.relationType(), e.weight())).toList());
    }

    private List<Conflict> conflicts(List<KnowledgeNode> existing, List<AiKnowledgeGraphDraft.Node> candidates) {
        Set<String> names = new HashSet<>();
        Set<String> codes = new HashSet<>();
        existing.forEach(n -> {
            names.add(n.getNodeName().strip());
            codes.add(n.getNodeCode());
        });
        List<Conflict> conflicts = new ArrayList<>();
        for (var node : candidates) {
            if (!names.add(node.name())) conflicts.add(new Conflict(node.code(), "已有同名知识点，保留原记录"));
            else if (!codes.add(node.code())) conflicts.add(new Conflict(node.code(), "编码已被占用，请重新预览"));
        }
        return List.copyOf(conflicts);
    }

    @Transactional
    public void confirm(String auth, Long courseId, String id) {
        confirm(auth, courseId, id, null);
    }

    @Transactional
    public void confirm(String auth, Long courseId, String id, List<String> selection) {
        Long teacherId = access.requireTeacher(auth, courseId);
        classes.lockForGraphImport(courseId).filter(c -> teacherId.equals(c.getTeacherId()))
                .orElseThrow(() -> new BusinessException(403, "课程不可用"));
        Pending item;
        synchronized (pending) {
            item = pending.get(id);
        }
        if (item == null || !item.expires().isAfter(Instant.now())
                || !courseId.equals(item.courseId()) || !teacherId.equals(item.teacherId())) {
            throw new BusinessException(409, "预览已失效，请重新生成");
        }
        var draft = item.preview().draft();
        var selected = selection == null ? null : new HashSet<>(selection);
        var retained = draft.nodes().stream().filter(n -> selected == null || selected.contains(n.code()))
                .sorted(Comparator.comparingInt(AiKnowledgeGraphDraft.Node::level)).toList();
        if (retained.isEmpty() || (selection != null && retained.size() != selection.size())) {
            throw new BusinessException(400, "请选择至少一个有效且不重复的候选知识点");
        }
        var existing = current(courseId, item.append());
        if (item.preview().conflicts().stream().anyMatch(c -> selected == null || selected.contains(c.code()))
                || !conflicts(existing, retained).isEmpty()) {
            throw new BusinessException(409, "所选知识点名称或编码已有冲突，请取消冲突项或重新预览");
        }

        Map<String, KnowledgeNode> imported = new HashMap<>();
        for (var source : retained) {
            var parent = imported.get(source.parentCode());
            var node = new KnowledgeNode();
            node.setCourseId(courseId);
            node.setNodeCode(source.code());
            node.setNodeName(source.name());
            node.setDescription(source.description());
            node.setSourceLocation(source.location());
            node.setSourceQuote(source.quote());
            node.setDifficulty(source.difficulty());
            node.setLevel(parent == null ? 1 : parent.getLevel() + 1);
            node.setParentId(parent == null ? null : parent.getId());
            node.setSourceType("AI");
            node.setStatus("CONFIRMED");
            imported.put(source.code(), nodes.save(node));
        }
        for (var source : draft.edges()) {
            if (!imported.containsKey(source.sourceCode()) || !imported.containsKey(source.targetCode())) continue;
            var edge = new KnowledgeEdge();
            edge.setSourceNodeId(imported.get(source.sourceCode()).getId());
            edge.setTargetNodeId(imported.get(source.targetCode()).getId());
            edge.setRelationType(source.relationType());
            edge.setWeight(BigDecimal.valueOf(source.weight()));
            edge.setSourceType("AI");
            edges.save(edge);
        }
        synchronized (pending) {
            pending.remove(id);
        }
    }
}
