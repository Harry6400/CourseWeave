package com.smartcourse.backend.teaching.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.CourseResource;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.repository.CourseResourceRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import org.springframework.stereotype.Service;

import java.util.*;

/** Shared invariants. Writers hold the owning course lock until their transaction commits. */
@Service
public class KnowledgeLinkService {
    private final TeachingClassRepository classes;
    private final KnowledgeNodeRepository nodes;
    private final CourseResourceRepository resources;
    private static final ObjectMapper json = new ObjectMapper();

    public KnowledgeLinkService(TeachingClassRepository classes, KnowledgeNodeRepository nodes,
                                CourseResourceRepository resources) {
        this.classes = classes;
        this.nodes = nodes;
        this.resources = resources;
    }

    private TeachingClass course(Long id) {
        return classes.findById(id).filter(c -> !c.getDeleted() && !"IMPORTED".equals(c.getClassType()))
                .orElseThrow(() -> new BusinessException(404, "课程不存在"));
    }

    public Long courseOf(Long classId) {
        return classes.courseIdOf(course(classId));
    }

    private JsonNode read(String value) {
        try {
            return json.readTree(value == null || value.isBlank() ? "null" : value);
        } catch (java.io.IOException e) {
            throw new BusinessException(409, "旧记录格式异常，请核对关联后再操作");
        }
    }

    private JsonNode catalog(Long courseId) {
        var catalog = read(course(courseId).getCourseInfoJson()).path("catalogNodes");
        if (!catalog.isMissingNode() && !catalog.isNull() && !catalog.isArray()) {
            throw new BusinessException(409, "原有课程目录格式异常");
        }
        return catalog;
    }

    private static long positiveId(JsonNode value) {
        if ((value.isIntegralNumber() || value.isTextual()) && value.asText().matches("[1-9][0-9]{0,17}")) {
            return Long.parseLong(value.asText());
        }
        throw new BusinessException(400, "目录及知识点必须使用有效的正整数编号");
    }

    private static Set<Long> ids(JsonNode list) {
        if (list.isMissingNode() || list.isNull()) return Set.of();
        if (!list.isArray()) throw new BusinessException(400, "关联知识点应为编号列表");
        Set<Long> result = new LinkedHashSet<>();
        for (var id : list) result.add(positiveId(id));
        return result;
    }

    public void validateCatalog(Long courseId, Long catalogNodeId) {
        if (catalogNodeId == null) return;
        for (var row : catalog(courseId)) {
            if (positiveId(row.path("id")) == catalogNodeId) return;
        }
        throw new BusinessException(400, "请选择当前课程中仍然存在的章节");
    }

    public List<Long> validateNodes(Long courseId, Collection<Long> requested, boolean required) {
        if (requested == null || requested.isEmpty()) {
            if (required) throw new BusinessException(400, "任务至少需要关联一个知识点");
            return List.of();
        }
        Set<Long> selected = new LinkedHashSet<>(requested);
        if (selected.contains(null)) throw new BusinessException(400, "知识点编号不能为空");
        long valid = nodes.findAllById(selected).stream()
                .filter(n -> !n.getDeleted() && courseId.equals(n.getCourseId()) && "CONFIRMED".equals(n.getStatus()))
                .count();
        if (valid != selected.size()) throw new BusinessException(400, "知识点已失效、未确认或不属于当前课程，请重新选择");
        return List.copyOf(selected);
    }

    private List<Long> courseRooms(Long courseId) {
        var root = course(courseId);
        var classIds = TeacherCourseAccess.group(classes.findByTeacherIdAndDeletedFalse(root.getTeacherId())).stream()
                .filter(c -> courseId.equals(c.id()))
                .flatMap(c -> c.members().stream()).map(TeachingClass::getId).toList();
        if (classIds.isEmpty()) throw new BusinessException(400, "请使用课程 ID 核对资料");
        return classIds;
    }

    public void validateCatalogUpdate(Long courseId, List<Map<String, Object>> catalogNodes) {
        Map<Long, String> types = new LinkedHashMap<>();
        Set<String> codes = new HashSet<>();
        Set<Long> links = new HashSet<>();
        JsonNode rows = json.valueToTree(catalogNodes);
        for (var row : rows) {
            long id = positiveId(row.path("id"));
            var type = row.path("nodeType").asText();
            if (types.putIfAbsent(id, type) != null || !Set.of("章", "节").contains(type)
                    || row.path("title").asText("").isBlank()) {
                throw new BusinessException(400, "章节编号重复、标题为空或类型无效");
            }
            String code = row.path("code").asText("").strip();
            if (!code.isBlank() && !codes.add(code)) throw new BusinessException(409, "章节编号 " + code + " 重复，请核对目录");
            links.addAll(ids(row.path("knowledgeNodeIds")));
        }
        for (var row : rows) {
            var parent = row.path("parentId");
            if ("章".equals(row.path("nodeType").asText()) ? !(parent.isMissingNode() || parent.isNull())
                    : !"章".equals(types.get(positiveId(parent)))) {
                throw new BusinessException(400, "每一节必须属于当前课程的一章");
            }
        }
        validateNodes(courseId, links, false);
        Set<Long> removed = new HashSet<>();
        for (var prior : catalog(courseId)) {
            long id = positiveId(prior.path("id"));
            if (!types.containsKey(id)) removed.add(id);
        }
        if (removed.isEmpty()) return;
        if (nodes.findByCourseIdAndDeletedFalse(courseId).stream().map(KnowledgeNode::getCatalogNodeId).anyMatch(removed::contains))
            throw new BusinessException(409, "章节下仍有知识点，请先解除关联");
        if (resources.findByClassIdInAndDeletedFalse(courseRooms(courseId)).stream()
                .anyMatch(r -> removed.contains(r.getCatalogNodeId())))
            throw new BusinessException(409, "章节下仍有资源，请先调整资源所属目录");
    }

    public List<Long> confirmedResourcePoints(Long courseId, CourseResource file) {
        return validateNodes(courseId, ids(read(file.getKnowledgeNodeIdsJson())), true);
    }

    public void requireUnlinked(Long courseId, Long nodeId) {
        for (var row : catalog(courseId)) {
            if (ids(row.path("knowledgeNodeIds")).contains(nodeId)) {
                throw new BusinessException(409, "知识点仍被目录「" + row.path("title").asText() + "」引用，请先解除关联");
            }
        }
        if (nodes.findById(nodeId).map(KnowledgeNode::getCatalogNodeId).isPresent())
            throw new BusinessException(409, "知识点仍属于课程目录，请先在目录解除关联");
        for (var file : resources.legacyLinkedFiles(courseRooms(courseId))) {
            if (ids(read(file.getKnowledgeNodeIdsJson())).contains(nodeId))
                throw new BusinessException(409, "请先在资源「" + file.getResourceTitle() + "」中解除这个知识点");
        }
    }
}
