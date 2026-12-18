package com.smartcourse.backend.teaching.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeEdgeRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.UpdateKnowledgeEdgeRequest;
import com.smartcourse.backend.teaching.dto.TeachingRequests.UpdateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.repository.KnowledgeEdgeRepository;
import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/knowledge")
public class KnowledgeController {

    private final KnowledgeNodeRepository knowledgeNodeRepository;
    private final KnowledgeEdgeRepository knowledgeEdgeRepository;
    private final TeachingClassRepository teachingClassRepository;
    private final TeacherCourseAccess access;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public KnowledgeController(
            KnowledgeNodeRepository knowledgeNodeRepository,
            KnowledgeEdgeRepository knowledgeEdgeRepository,
            TeachingClassRepository teachingClassRepository,
            TeacherCourseAccess access
    ) {
        this.knowledgeNodeRepository = knowledgeNodeRepository;
        this.knowledgeEdgeRepository = knowledgeEdgeRepository;
        this.teachingClassRepository = teachingClassRepository;
        this.access = access;
    }

    @PostMapping("/nodes")
    public ApiResponse<KnowledgeNode> createNode(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody CreateKnowledgeNodeRequest request) {
        access.requireTeacher(auth, request.courseId());
        checkParent(auth, request.courseId(), request.parentId());
        KnowledgeNode node = new KnowledgeNode();
        node.setCourseId(request.courseId());
        node.setCatalogNodeId(request.catalogNodeId());
        node.setNodeName(request.nodeName());
        node.setNodeCode(request.nodeCode());
        node.setDescription(request.description());
        node.setDifficulty(request.difficulty());
        node.setLevel(request.level());
        node.setParentId(request.parentId());
        node.setSourceType("MANUAL");
        node.setStatus("CONFIRMED");
        return ApiResponse.success(knowledgeNodeRepository.save(node));
    }

    @PostMapping("/edges")
    public ApiResponse<KnowledgeEdge> createEdge(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody CreateKnowledgeEdgeRequest request) {
        var source = ownedNode(auth, request.sourceNodeId());
        var target = ownedNode(auth, request.targetNodeId());
        if (!source.getCourseId().equals(target.getCourseId()) || source.getId().equals(target.getId())) {
            throw new BusinessException(400, "请选择同一课程的两个不同知识点");
        }
        KnowledgeEdge edge = new KnowledgeEdge();
        edge.setSourceNodeId(request.sourceNodeId());
        edge.setTargetNodeId(request.targetNodeId());
        edge.setRelationType(request.relationType());
        BigDecimal weight = request.weight();
        edge.setWeight(weight == null ? BigDecimal.ONE : weight);
        edge.setSourceType("MANUAL");
        return ApiResponse.success(knowledgeEdgeRepository.save(edge));
    }

    @GetMapping("/graph")
    public ApiResponse<Map<String, Object>> graph(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam Long courseId) {
        access.requireTeacher(auth, courseId);
        List<KnowledgeNode> nodes = knowledgeNodeRepository.findByCourseIdAndDeletedFalse(courseId);
        Set<Long> nodeIds = nodes.stream().map(KnowledgeNode::getId).collect(Collectors.toSet());
        return ApiResponse.success(Map.of(
                "nodes", nodes,
                "edges", knowledgeEdgeRepository.findByDeletedFalse().stream()
                        .filter(edge -> nodeIds.contains(edge.getSourceNodeId()) && nodeIds.contains(edge.getTargetNodeId()))
                        .toList()
        ));
    }

    @PutMapping("/nodes/{nodeId}")
    public ApiResponse<KnowledgeNode> updateNode(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long nodeId, @RequestBody UpdateKnowledgeNodeRequest request) {
        KnowledgeNode node = ownedNode(auth, nodeId);
        if (request.courseId() != null && !node.getCourseId().equals(request.courseId())) {
            throw new BusinessException(400, "不能更换知识点所属课程");
        }
        checkParent(auth, node.getCourseId(), request.parentId());
        if (request.catalogNodeId() != null) {
            node.setCatalogNodeId(request.catalogNodeId());
        }
        if (request.nodeName() != null) {
            node.setNodeName(request.nodeName());
        }
        if (request.nodeCode() != null) {
            node.setNodeCode(request.nodeCode());
        }
        if (request.description() != null) {
            node.setDescription(request.description());
        }
        if (request.difficulty() != null) {
            node.setDifficulty(request.difficulty());
        }
        if (request.level() != null) {
            node.setLevel(request.level());
        }
        if (request.parentId() != null) {
            if (request.parentId().equals(nodeId)) {
                throw new BusinessException(400, "不能将自己设为父节点");
            }
            node.setParentId(request.parentId());
        }
        return ApiResponse.success(knowledgeNodeRepository.save(node));
    }

    @DeleteMapping("/nodes/{nodeId}")
    public ApiResponse<Void> deleteNode(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long nodeId) {
        KnowledgeNode node = ownedNode(auth, nodeId);
        node.setDeleted(true);
        knowledgeNodeRepository.save(node);
        return ApiResponse.success();
    }

    @PutMapping("/edges/{edgeId}")
    public ApiResponse<KnowledgeEdge> updateEdge(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long edgeId, @RequestBody UpdateKnowledgeEdgeRequest request) {
        KnowledgeEdge edge = knowledgeEdgeRepository.findById(edgeId)
                .orElseThrow(() -> new BusinessException(6001, "关系不存在"));
        ownedNode(auth, edge.getSourceNodeId());
        ownedNode(auth, edge.getTargetNodeId());
        if (request.relationType() != null) {
            edge.setRelationType(request.relationType());
        }
        if (request.weight() != null) {
            edge.setWeight(request.weight());
        }
        return ApiResponse.success(knowledgeEdgeRepository.save(edge));
    }

    @DeleteMapping("/edges/{edgeId}")
    public ApiResponse<Void> deleteEdge(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable Long edgeId) {
        KnowledgeEdge edge = knowledgeEdgeRepository.findById(edgeId)
                .orElseThrow(() -> new BusinessException(6001, "关系不存在"));
        ownedNode(auth, edge.getSourceNodeId());
        ownedNode(auth, edge.getTargetNodeId());
        edge.setDeleted(true);
        knowledgeEdgeRepository.save(edge);
        return ApiResponse.success();
    }

    @GetMapping("/courses")
    public ApiResponse<List<Map<String, Object>>> getTeacherCourses(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        Long teacherId = access.teacherId(authorization);
        List<TeachingClass> classes = teachingClassRepository.findByTeacherIdAndDeletedFalse(teacherId);

        Set<String> seenCourses = new HashSet<>();
        List<Map<String, Object>> courses = new ArrayList<>();

        for (TeachingClass tc : classes) {
            if ("IMPORTED".equals(tc.getClassType())) continue;
            Map<String, Object> courseInfo = parseCourseInfo(tc.getCourseInfoJson());
            String courseName = String.valueOf(courseInfo.getOrDefault("courseName", tc.getClassName()));

            if (!seenCourses.contains(courseName)) {
                seenCourses.add(courseName);
                Map<String, Object> course = new LinkedHashMap<>();
                course.put("id", tc.getId());
                course.put("courseName", courseName);
                course.put("className", tc.getClassName());
                course.put("semester", tc.getSemester());
                courses.add(course);
            }
        }

        return ApiResponse.success(courses);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseCourseInfo(String courseInfoJson) {
        if (courseInfoJson == null || courseInfoJson.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(courseInfoJson, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }

    private KnowledgeNode ownedNode(String auth, Long id) {
        if (id == null) throw new BusinessException(400, "请指定知识点");
        KnowledgeNode node = knowledgeNodeRepository.findById(id).filter(n -> !n.getDeleted())
                .orElseThrow(() -> new BusinessException(404, "知识点不存在"));
        access.requireTeacher(auth, node.getCourseId());
        return node;
    }

    private void checkParent(String auth, Long courseId, Long parentId) {
        if (parentId != null && !courseId.equals(ownedNode(auth, parentId).getCourseId())) {
            throw new BusinessException(400, "父节点必须属于当前课程");
        }
    }
}
