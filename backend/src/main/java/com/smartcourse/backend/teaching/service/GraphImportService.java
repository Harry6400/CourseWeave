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
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class GraphImportService {
    public record Preview(String id, AiKnowledgeGraphDraft draft) {}
    private record Pending(Long courseId, Long teacherId, Instant expires, AiKnowledgeGraphDraft draft) {}
    // Short-lived local previews. Never accept a graph supplied by the browser on confirmation.
    private final Map<String, Pending> pending = new LinkedHashMap<>();
    private final TeachingClassRepository classes;
    private final KnowledgeNodeRepository nodes;
    private final KnowledgeEdgeRepository edges;
    private final AiKnowledgeGraphService generator;
    private final TeacherCourseAccess access;

    public GraphImportService(TeachingClassRepository classes, KnowledgeNodeRepository nodes,
                              KnowledgeEdgeRepository edges, AiKnowledgeGraphService generator, TeacherCourseAccess access) {
        this.access = access;
        this.classes = classes;
        this.nodes = nodes;
        this.edges = edges;
        this.generator = generator;
    }

    private void checkEmpty(Long courseId) {
        if (!nodes.findByCourseIdAndDeletedFalse(courseId).isEmpty()) {
            throw new BusinessException(409, "课程已有图谱，请刷新查看。现有内容已保留");
        }
    }

    public Preview preview(String authorization, Long courseId, MultipartFile file) {
        Long teacherId = access.requireTeacher(authorization, courseId);
        checkEmpty(courseId);
        var draft = generator.generateDraft(courseId, file);
        String id = UUID.randomUUID().toString();
        synchronized (pending) {
            pending.values().removeIf(p -> p.expires().isBefore(Instant.now()));
            if (pending.size() >= 64) pending.remove(pending.keySet().iterator().next());
            pending.put(id, new Pending(courseId, teacherId, Instant.now().plusSeconds(900), draft));
        }
        return new Preview(id, draft);
    }

    @Transactional
    public void confirm(String authorization, Long courseId, String id) {
        Long teacherId = access.requireTeacher(authorization, courseId);
        Pending preview;
        synchronized (pending) {
            preview = pending.get(id);
        }
        if (preview == null || !preview.expires().isAfter(Instant.now())
                || !courseId.equals(preview.courseId()) || !teacherId.equals(preview.teacherId())) {
            throw new BusinessException(409, "预览已失效，请重新生成");
        }
        classes.lockForGraphImport(courseId).filter(c -> teacherId.equals(c.getTeacherId()))
                .orElseThrow(() -> new BusinessException(403, "课程不可用"));
        checkEmpty(courseId);
        Map<String, Long> ids = new HashMap<>();
        for (var source : preview.draft().nodes().stream()
                .sorted(Comparator.comparingInt(AiKnowledgeGraphDraft.Node::level)).toList()) {
            var node = new KnowledgeNode();
            node.setCourseId(courseId);
            node.setNodeCode(source.code());
            node.setNodeName(source.name());
            node.setDescription(source.description());
            node.setSourceLocation(source.location());
            node.setSourceQuote(source.quote());
            node.setDifficulty(source.difficulty());
            node.setLevel(source.level());
            node.setParentId(ids.get(source.parentCode()));
            node.setSourceType("AI");
            node.setStatus("CONFIRMED");
            ids.put(source.code(), nodes.save(node).getId());
        }
        for (var source : preview.draft().edges()) {
            var edge = new KnowledgeEdge();
            edge.setSourceNodeId(ids.get(source.sourceCode()));
            edge.setTargetNodeId(ids.get(source.targetCode()));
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
