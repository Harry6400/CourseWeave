package com.smartcourse.backend.teaching.reference;

import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.common.TaskKnowledge;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.dto.KnowledgeReferenceRequest;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReferenceService implements TaskKnowledge {
    public record Evidence(Long id, String nodeName, String nodeCode, Long catalogNodeId, String description,
                           String sourceType, String sourceLocation, String sourceQuote) {
        static Evidence from(KnowledgeNode n) {
            return new Evidence(n.getId(), n.getNodeName(), n.getNodeCode(), n.getCatalogNodeId(), n.getDescription(),
                    n.getSourceType(), n.getSourceLocation(), n.getSourceQuote());
        }
    }
    @Schema(name = "KnowledgeReferenceSelection")
    public record Selection(Long courseId, Long classId, String className, long graphVersion, List<Evidence> nodes) {}
    @Schema(name = "KnowledgeReferenceReceipt")
    public record Receipt(Long id, LocalDateTime createdAt, Selection selection) {}

    private static final ObjectMapper JSON = new ObjectMapper();
    private final TeacherCourseAccess access;
    private final GraphRevisions revisions;
    private final KnowledgeNodeRepository nodes;
    private final ReferenceRepository references;

    public ReferenceService(TeacherCourseAccess access, GraphRevisions revisions,
                            KnowledgeNodeRepository nodes, ReferenceRepository references) {
        this.access = access;
        this.revisions = revisions;
        this.nodes = nodes;
        this.references = references;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Selection validate(String auth, KnowledgeReferenceRequest request) {
        return select(access.course(access.teacherId(auth), request.courseId()), request);
    }

    private Selection select(TeacherCourseAccess.Course course, KnowledgeReferenceRequest request) {
        var target = course.members().stream().filter(c -> c.getId().equals(request.classId())).findFirst()
                .orElseThrow(() -> new BusinessException(403, "请选择本课程的教学班"));
        if (!"OPEN".equals(target.getStatus())) throw new BusinessException(409, "教学班已关闭");
        var ids = request.knowledgeNodeIds();
        if (ids == null || ids.isEmpty() || ids.size() > 100 || ids.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new BusinessException(400, "请选择 1 到 100 个有效知识点");
        }
        revisions.check(course.id(), request.graphVersion());
        var unique = ids.stream().distinct().sorted().toList();
        var selected = nodes.findByCourseIdAndIdInAndDeletedFalseAndStatusOrderById(course.id(), unique, "CONFIRMED");
        if (selected.size() != unique.size()) {
            throw new BusinessException(422, "包含已删除、未确认或不属于本课程的知识点，请重新选择");
        }
        return new Selection(course.id(), target.getId(), target.getClassName(), request.graphVersion(),
                selected.stream().map(Evidence::from).toList());
    }

    // The course locks and the snapshot must survive until the task writer commits or rolls back.
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Confirmed confirmForTask(String authorization, Long courseId, Long classId,
                                    Long graphVersion, List<Long> knowledgeNodeIds) {
        var receipt = confirm(authorization,
                new KnowledgeReferenceRequest(courseId, classId, graphVersion, knowledgeNodeIds));
        return new Confirmed(receipt.id(), receipt.selection().nodes().stream().map(Evidence::id).toList());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Receipt confirm(String auth, KnowledgeReferenceRequest request) {
        Long teacherId = access.teacherId(auth);
        var course = access.lockCourse(auth, request.courseId(), request.classId());
        var selection = select(course, request);
        try {
            String snapshot = JSON.writeValueAsString(selection);
            String key = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(("v1/" + teacherId + "/" + snapshot).getBytes(StandardCharsets.UTF_8)));
            var record = references.findByFingerprint(key)
                    .orElseGet(() -> references.save(new KnowledgeReference(teacherId, selection, key, snapshot)));
            return new Receipt(record.id(), record.createdAt(), selection);
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("无法保存知识点引用", e);
        }
    }

    public List<ReferenceSummary> history(String auth, Long courseId, Long before) {
        Long teacherId = access.requireTeacher(auth, courseId);
        return references.history(courseId, teacherId, before == null ? Long.MAX_VALUE : before, PageRequest.of(0, 20));
    }

    public Receipt get(String auth, Long courseId, Long id) {
        Long teacherId = access.requireTeacher(auth, courseId);
        var record = references.findByIdAndCourseIdAndTeacherId(id, courseId, teacherId)
                .orElseThrow(() -> new BusinessException(404, "引用记录不存在"));
        try {
            return new Receipt(record.id(), record.createdAt(), JSON.readValue(record.snapshot(), Selection.class));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法读取知识点引用", e);
        }
    }
}
